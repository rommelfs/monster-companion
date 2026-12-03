"""Safety boundaries for the read-only native investigation tool; no device access."""
import importlib.util
from pathlib import Path
import struct
import unittest

spec = importlib.util.spec_from_file_location(
    'jdwp_probe', Path(__file__).resolve().parents[1] / 'scripts/probe-native-jdwp.py')
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


def string(value):
    value = value.encode()
    return struct.pack('>I', len(value)) + value


class FakeVM:
    def __init__(self):
        self.pending = bytearray()
        self.sent = []

    def sendall(self, packet):
        if packet == probe.HANDSHAKE:
            self.pending.extend(packet)
            return
        length, request, flags, group, command = struct.unpack('>IIBBB', packet[:11])
        self.sent.append((group, command))
        if (group, command) == (1, 7):
            data = struct.pack('>IIIII', 8, 8, 8, 8, 8)
        elif (group, command) == (1, 1):
            data = string('Test VM') + struct.pack('>II', 1, 8) + string('8') + string('Dalvik')
        elif (group, command) == (1, 2):
            data = struct.pack('>I', 0)
        else:
            raise AssertionError('Unexpected command in the fake VM')
        self.pending.extend(struct.pack('>IIBH', len(data) + 11, request, 0x80, 0) + data)

    def recv(self, count):
        # Fragment the header and payload like a real network stream may do.
        count = min(count, 3, len(self.pending))
        result = bytes(self.pending[:count])
        del self.pending[:count]
        return result


class MetadataSafetyTests(unittest.TestCase):
    def modern_graph(self, cycle=False, connected=False):
        # A registered channel alone must not be reported as a working runtime.
        client = object.__new__(probe.MetadataClient)
        null = b'\0'
        values = {('thread', 'mActivities'): b'activities',
                  ('activities', 'mArray'): b'records',
                  ('record', 'activity'): b'activity',
                  ('activity', 'lastEngine'): b'engine',
                  ('engine', 'pluginRegistry'): b'registry',
                  ('registry', 'plugins'): b'plugins',
                  ('plugins', 'table'): b'buckets',
                  ('node', 'value'): b'plugin',
                  ('node', 'next'): b'node' if cycle else null,
                  ('plugin', 'eventEmitter'): b'emitter',
                  ('plugin', 'controller'): b'controller',
                  ('plugin', 'methodChannel'): b'method',
                  ('plugin', 'eventChannel'): b'events',
                  ('emitter', 'sink'): b'sink' if connected else null,
                  ('controller', 'runtime'): b'runtime' if connected else null,
                  ('controller', 'binding'): b'binding' if connected else null}
        signatures = {b'record': 'Landroid/app/ActivityThread$ActivityClientRecord;',
                      b'activity': 'Lcom/speediance/faraday/MainActivity;',
                      b'plugin': 'Lother/Plugin;' if cycle else
                      'Lcom/speediance/speediance_voice/SpeedianceVoicePlugin;'}
        client.static_reference = lambda *args: b'thread'
        client.field = lambda obj, name: values[(obj.decode(), name)]
        client.references = lambda obj: [b'record'] if obj == b'records' else [b'node']
        client.signature = signatures.__getitem__
        return client

    def test_registered_modern_channels_do_not_imply_connected_runtime(self):
        result = self.modern_graph().inspect_modern_voice_routing()
        self.assertTrue(result['modern_plugin_found'])
        self.assertTrue(result['method_channel_present'])
        for key in ('event_sink_connected', 'runtime_present', 'runtime_binding_present'):
            self.assertFalse(result[key])
            self.assertTrue(self.modern_graph(connected=True).inspect_modern_voice_routing()[key])

    def test_modern_routing_rejects_plugin_map_cycle(self):
        with self.assertRaisesRegex(ValueError, 'Repeated or oversized'):
            self.modern_graph(cycle=True).inspect_modern_voice_routing()

    def test_fragmented_protocol_and_missing_class(self):
        vm = FakeVM()
        client = probe.MetadataClient(vm)
        self.assertEqual(client.version()['protocol'], '1.8')
        self.assertEqual(client.inspect('Lmissing/Plugin;')['loaded_classes'], 0)
        self.assertEqual(vm.sent, [(1, 7), (1, 1), (1, 2)])

    def test_mutation_execution_and_suspension_are_rejected_before_send(self):
        forbidden = {(1, 8), (1, 9), (1, 10), (1, 11), (1, 18),
                     (3, 2), (3, 3), (3, 4), (9, 3), (9, 6),
                     (10, 1), (13, 3), (15, 1), (16, 2), (2, 16)}
        for routing in (False, True):
            vm = FakeVM()
            client = probe.MetadataClient(vm, routing=routing)
            for group, command in forbidden:
                with self.subTest(routing=routing, command=(group, command)):
                    with self.assertRaises(ValueError):
                        client.command(group, command)
            self.assertEqual(vm.sent, [(1, 7)])

    def test_default_mode_cannot_read_reference_fields(self):
        vm = FakeVM()
        client = probe.MetadataClient(vm)
        for group, command in probe.ROUTING_READS:
            with self.assertRaises(ValueError):
                client.command(group, command)
        self.assertEqual(vm.sent, [(1, 7)])

    def test_read_only_routing_allowlist_excludes_execution(self):
        self.assertEqual(probe.ROUTING_READS,
                         {(2, 1), (2, 6), (3, 1), (9, 1), (9, 2), (13, 1), (13, 2)})

    def test_truncated_and_negative_lengths_are_rejected(self):
        with self.assertRaises(ValueError):
            probe.Reader(b'\x00').uint()
        with self.assertRaises(ValueError):
            probe.Reader(b'').take(-1)


if __name__ == '__main__':
    unittest.main()
