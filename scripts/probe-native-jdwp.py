#!/usr/bin/env python3
"""Read Speediance class metadata through an existing JDWP endpoint.

Uses trusted ADB access as shell, never enables root/debugging, suspends threads,
invokes app methods, creates VM objects, writes fields, or reads account/session data. Optional routing inspection follows only reference fields.
An ephemeral host forwarding rule is always removed. No debugger breakpoints.
"""
import argparse
import json
import socket
import struct
import subprocess

HANDSHAKE = b'JDWP-Handshake'
ALLOWED = frozenset({(1, 1), (1, 2), (1, 7), (2, 4), (2, 5)})
ROUTING_READS = frozenset({(2, 1), (2, 6), (3, 1), (9, 1), (9, 2), (13, 1), (13, 2)})


class Reader:
    def __init__(self, data):
        self.data, self.offset = data, 0

    def take(self, length):
        if length < 0 or self.offset + length > len(self.data):
            raise ValueError('Truncated JDWP response')
        value = self.data[self.offset:self.offset + length]
        self.offset += length
        return value

    def uint(self, size=4):
        return int.from_bytes(self.take(size), 'big')

    def string(self):
        return self.take(self.uint()).decode('utf-8', errors='replace')


class MetadataClient:
    def __init__(self, stream, routing=False):
        # Small sequential debugger RPCs otherwise suffer delayed-ACK/Nagle stalls
        # through the local ADB TCP forward. No debugger command is added.
        if isinstance(stream,socket.socket) and stream.family in (socket.AF_INET,socket.AF_INET6):stream.setsockopt(socket.IPPROTO_TCP,socket.TCP_NODELAY,1)
        self.allowed = ALLOWED | (ROUTING_READS if routing else frozenset())
        self.fields_cache = {}
        self.stream, self.sequence, self.commands = stream, 0, []
        stream.sendall(HANDSHAKE)
        if self.exact(len(HANDSHAKE)) != HANDSHAKE:
            raise RuntimeError('JDWP handshake failed')
        sizes = Reader(self.command(1, 7))
        self.field_size, self.method_size, self.object_size, self.type_size, self.frame_size = [sizes.uint() for _ in range(5)]
        if any(size < 1 or size > 8 for size in (self.field_size, self.method_size, self.object_size, self.type_size, self.frame_size)):
            raise ValueError('Unsupported JDWP ID size')

    def exact(self, count):
        data = bytearray()
        while len(data) < count:
            chunk = self.stream.recv(count - len(data))
            if not chunk:
                raise EOFError('JDWP connection closed')
            data.extend(chunk)
        return bytes(data)

    def command(self, group, command, payload=b''):
        if (group, command) not in self.allowed:
            raise ValueError('Command is outside the read-only metadata allowlist')
        self.sequence += 1
        request = self.sequence
        self.commands.append([group, command])
        self.stream.sendall(struct.pack('>IIBBB', len(payload) + 11, request, 0, group, command) + payload)
        for _ in range(32):
            header = self.exact(11)
            length, response, flags = struct.unpack('>IIB', header[:9])
            if length < 11 or length > 2_000_000:
                raise ValueError('Invalid JDWP packet size')
            body = self.exact(length - 11)
            if flags & 0x80:
                error = int.from_bytes(header[9:11], 'big')
                if response != request:
                    raise RuntimeError('Unexpected JDWP reply ID')
                if error:
                    raise RuntimeError(f'JDWP metadata error {error}')
                return body
            # Only tolerate unsolicited non-suspending event packets.
            if tuple(header[9:11]) != (64, 100) or not body or body[0] != 0:
                raise RuntimeError('Unexpected debugger event; closing the session')
        raise RuntimeError('Too many JDWP events')

    def version(self):
        result = Reader(self.command(1, 1))
        result.string()  # VM description is not needed in the report.
        major, minor = result.uint(), result.uint()
        version, name = result.string(), result.string()
        return dict(protocol=f'{major}.{minor}', vm_version=version, vm_name=name)

    def inspect(self, signature):
        encoded = signature.encode()
        result = Reader(self.command(1, 2, struct.pack('>I', len(encoded)) + encoded))
        count = result.uint()
        if count > 16:
            raise ValueError('Unexpected class loader count')
        classes = []
        for _ in range(count):
            result.uint(1)
            type_id = result.take(self.type_size)
            status = result.uint()
            members = {}
            for command, size, kind in [(4, self.field_size, 'fields'), (5, self.method_size, 'methods')]:
                data = Reader(self.command(2, command, type_id))
                total = data.uint()
                if total > 10000:
                    raise ValueError('Unexpected member count')
                entries = []
                for _ in range(total):
                    data.take(size)
                    name, descriptor, modifiers = data.string(), data.string(), data.uint()
                    entries.append(dict(name=name, descriptor=descriptor, modifiers=modifiers))
                members[kind] = entries
            classes.append(dict(status=status, **members))
        return dict(signature=signature, loaded_classes=count, classes=classes)


    def loaded_type(self, signature):
        encoded = signature.encode()
        result = Reader(self.command(1, 2, struct.pack('>I', len(encoded)) + encoded))
        if result.uint() != 1:
            raise ValueError('Expected exactly one loaded class: ' + signature)
        result.uint(1)
        return result.take(self.type_size)

    def object_type(self, object_id):
        result = Reader(self.command(9, 1, object_id))
        result.uint(1)
        return result.take(self.type_size)

    def signature(self, object_id):
        return Reader(self.command(2, 1, self.object_type(object_id))).string()

    def find_field(self, type_id, name):
        for _ in range(10):
            if not any(type_id):
                break
            if type_id not in self.fields_cache:
                data = Reader(self.command(2, 4, type_id))
                entries = {}
                count = data.uint()
                if count > 10000:
                    raise ValueError('Unexpected field count')
                for _ in range(count):
                    field_id = data.take(self.field_size)
                    field_name, descriptor, modifiers = data.string(), data.string(), data.uint()
                    entries[field_name] = (field_id, descriptor, modifiers)
                self.fields_cache[type_id] = entries
            if name in self.fields_cache[type_id]:
                return type_id, self.fields_cache[type_id][name]
            type_id = self.command(3, 1, type_id)
        raise ValueError('Field not found: ' + name)

    def reference_value(self, reader):
        tag = reader.take(1)
        if tag not in [b'L', b'[', b's', b't', b'g', b'l', b'c']:
            raise ValueError('Expected object-reference metadata')
        return reader.take(self.object_size)

    def field(self, object_id, name):
        owner, (field_id, descriptor, modifiers) = self.find_field(self.object_type(object_id), name)
        if not descriptor.startswith(('L', '[')) or modifiers & 8:
            raise ValueError('Only instance reference fields are inspected')
        data = Reader(self.command(9, 2, object_id + struct.pack('>I', 1) + field_id))
        if data.uint() != 1:
            raise ValueError('Unexpected field reply')
        return self.reference_value(data)

    def static_reference(self, signature, name):
        type_id = self.loaded_type(signature)
        owner, (field_id, descriptor, modifiers) = self.find_field(type_id, name)
        if not descriptor.startswith(('L', '[')) or not modifiers & 8:
            raise ValueError('Expected a static reference')
        data = Reader(self.command(2, 6, owner + struct.pack('>I', 1) + field_id))
        if data.uint() != 1:
            raise ValueError('Unexpected static field reply')
        return self.reference_value(data)

    def references(self, array_id):
        if not self.signature(array_id).startswith('[L'):
            raise ValueError('Only object arrays are inspected')
        length = Reader(self.command(13, 1, array_id)).uint()
        if length > 512:
            raise ValueError('Reference array too large for this bounded probe')
        data = Reader(self.command(13, 2, array_id + struct.pack('>II', 0, length)))
        if data.take(1) not in [b'L', b'[', b's', b't', b'g', b'l', b'c']:
            raise ValueError('Expected object-array metadata')
        count = data.uint()
        if count != length:
            raise ValueError('Unexpected array length')
        return [self.reference_value(data) for _ in range(count)]

    def inspect_voice_routing(self):
        # Follow only known framework/plugin reference fields. Never read string contents,
        # account/session payloads, heap snapshots, or the plugin page-state/config fields.
        activity_thread = self.static_reference('Landroid/app/ActivityThread;', 'sCurrentActivityThread')
        activities = self.field(activity_thread, 'mActivities')
        records = self.references(self.field(activities, 'mArray'))
        activity = None
        for record in records:
            if any(record) and self.signature(record) == 'Landroid/app/ActivityThread$ActivityClientRecord;':
                candidate = self.field(record, 'activity')
                if any(candidate) and self.signature(candidate) == 'Lcom/speediance/faraday/MainActivity;':
                    activity = candidate
                    break
        if activity is None:
            return dict(activity_found=False)
        engine = self.field(activity, 'lastEngine')
        if not any(engine):
            return dict(activity_found=True, engine_present=False)
        registry = self.field(engine, 'pluginRegistry')
        plugin_map = self.field(registry, 'plugins')
        table = self.field(plugin_map, 'table')
        seen = set()
        for bucket in self.references(table):
            node = bucket
            while any(node) and len(seen) < 128:
                if node in seen:
                    raise ValueError('Repeated map node')
                seen.add(node)
                plugin = self.field(node, 'value')
                if any(plugin) and self.signature(plugin) == 'Lcom/speediance/voice_assistant_plugin/VoiceAssistantPlugin;':
                    return dict(activity_found=True, engine_present=True,
                                voice_plugin_found=True,
                                event_sink_connected=any(self.field(plugin, 'eventSink')),
                                voice_processor_present=any(self.field(plugin, 'voiceProcessor')))
                node = self.field(node, 'next')
        return dict(activity_found=True, engine_present=True, voice_plugin_found=False)

    def inspect_modern_voice_routing(self):
        """3.15.02 bridge presence only; never read event/credential payloads."""
        thread = self.static_reference('Landroid/app/ActivityThread;', 'sCurrentActivityThread')
        records = self.references(self.field(self.field(thread, 'mActivities'), 'mArray'))
        activity = None
        for record in records:
            if any(record) and self.signature(record) == 'Landroid/app/ActivityThread$ActivityClientRecord;':
                candidate = self.field(record, 'activity')
                if any(candidate) and self.signature(candidate) == 'Lcom/speediance/faraday/MainActivity;':
                    activity = candidate
                    break
        if activity is None:
            return dict(activity_found=False)
        engine = self.field(activity, 'lastEngine')
        if not any(engine):
            return dict(activity_found=True, engine_present=False)
        table = self.field(self.field(self.field(engine, 'pluginRegistry'), 'plugins'), 'table')
        seen = set()
        for bucket in self.references(table):
            node = bucket
            while any(node):
                if node in seen or len(seen) >= 128:
                    raise ValueError('Repeated or oversized plugin map')
                seen.add(node)
                plugin = self.field(node, 'value')
                if any(plugin) and self.signature(plugin) == 'Lcom/speediance/speediance_voice/SpeedianceVoicePlugin;':
                    emitter = self.field(plugin, 'eventEmitter')
                    controller = self.field(plugin, 'controller')
                    return dict(activity_found=True, engine_present=True,
                                modern_plugin_found=True,
                                method_channel_present=any(self.field(plugin, 'methodChannel')),
                                event_channel_present=any(self.field(plugin, 'eventChannel')),
                                event_sink_connected=bool(any(emitter) and any(self.field(emitter, 'sink'))),
                                controller_present=any(controller),
                                runtime_present=bool(any(controller) and any(self.field(controller, 'runtime'))),
                                runtime_binding_present=bool(any(controller) and any(self.field(controller, 'binding'))))
                node = self.field(node, 'next')
        return dict(activity_found=True, engine_present=True, modern_plugin_found=False)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True, help='Trusted ADB device serial')
    parser.add_argument('--adb', default='adb')
    parser.add_argument('--inspect-routing', action='store_true',
                        help='Also follow bounded framework/plugin object references, without invoking methods')
    parser.add_argument('--inspect-modern-routing', action='store_true',
                        help='Read presence of the 3.15.02 voice bridge, never its events or credentials')
    args = parser.parse_args()
    base = [args.adb, '-s', args.serial]

    def adb(*command):
        return subprocess.check_output(base + list(command), text=True, timeout=10).strip()

    identity = adb('shell', 'id')
    if not identity.startswith('uid=2000(shell)'):
        raise SystemExit('This probe requires the existing non-root ADB shell identity.')
    pid = adb('shell', 'pidof', 'com.speediance.faraday')
    if not pid.isdigit():
        raise SystemExit('Expected exactly one running Speediance process.')
    port = adb('forward', 'tcp:0', f'jdwp:{pid}')
    if not port.isdigit():
        raise SystemExit('ADB did not allocate a local port.')
    try:
        with socket.create_connection(('127.0.0.1', int(port)), timeout=3) as stream:
            stream.settimeout(3)
            client = MetadataClient(stream, routing=args.inspect_routing or args.inspect_modern_routing)
            report = dict(adb_uid=2000, root_enabled_by_probe=False, vm=client.version(), classes=[
                client.inspect('Lcom/speediance/faraday/MainActivity;'),
                client.inspect('Lcom/speediance/voice_assistant_plugin/VoiceAssistantPlugin;'),
                client.inspect('Lio/flutter/plugin/common/EventChannel$EventSink;'),
            ], commands_sent=client.commands,
                app_method_invocations=False, thread_suspensions=False,
                field_reads=False, field_writes=False)
            if args.inspect_routing:
                report['routing'] = client.inspect_voice_routing()
                report['field_reads'] = True
            if args.inspect_modern_routing:
                report['modern_routing'] = client.inspect_modern_voice_routing()
                report['field_reads'] = True
            print(json.dumps(report, ensure_ascii=False, indent=2))
    finally:
        adb('forward', '--remove', f'tcp:{port}')


if __name__ == '__main__':
    main()
