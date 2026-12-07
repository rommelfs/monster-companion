#!/usr/bin/env python3
"""Read only selected Speediance profile-cache records through existing non-root ADB/JDWP.

No methods, suspend, writes, heap scans or authentication requests. Direct token/password
preference keys are never read. Embedded credentials in profile JSON are discarded in memory.
Only field schemas and a small identity projection can leave this process in profile mode.
The separate weight mode reads only the stored main weight and unit.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import socket
import struct
import subprocess

spec = importlib.util.spec_from_file_location('metadata_probe', Path(__file__).with_name('probe-native-jdwp.py'))
base_probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base_probe)
PROFILE_KEYS = frozenset({'flutter.users', 'flutter.HealthUserInfo'})
CONFIG_KEYS = frozenset({'flutter.urlType', 'flutter.healthUrlType'})
SECRET = re.compile(r'token|password|secret|credential|authorization|cookie|session', re.I)
IDENTITY = frozenset({'appUserId', 'username', 'email', 'serverType'})


def project(value):
    """Export only the flat account records, never nested medals, health data or credentials."""
    if isinstance(value, dict):
        uid = value.get('appUserId')
        if type(uid) is not int or uid <= 0:
            return None
        return {key: child for key, child in value.items() if key in IDENTITY
                and isinstance(child, (str, int, type(None))) and not isinstance(child, bool)}
    if isinstance(value, list):
        if len(value) > 256:
            raise ValueError('Too many cached profile records')
        return [v for v in (project(v) for v in value) if v]
    return None


def schema(value, depth=0):
    if depth > 4:
        return type(value).__name__
    if isinstance(value, dict):
        return {('[numeric-key]' if key.isdigit() else key): schema(child, depth + 1)
                for key, child in value.items() if not SECRET.search(key)}
    if isinstance(value, list):
        return {'type': 'list', 'length': len(value), 'sample_schema': schema(value[0], depth + 1) if value else None}
    return type(value).__name__


def identity_status(records, metadata):
    users = records.get('flutter.users') or []
    health = records.get('flutter.HealthUserInfo') or {}
    server = metadata.get('flutter.healthUrlType', {}).get('configuration')
    keys = [(u.get('serverType'), u.get('appUserId')) for u in users]
    valid = bool(keys) and all(type(s) is int and s > 0 and type(i) is int and i > 0 for s, i in keys)
    unique = valid and len(set(keys)) == len(keys)
    active = (server, health.get('appUserId'))
    return {'cached_profiles': len(users), 'region_and_id_keys_valid': valid,
            'region_and_id_keys_unique': unique,
            'current_health_cache_matches_one_profile': unique and keys.count(active) == 1,
            'binding_source': 'cached_health_profile', 'live_ui_verified_by_probe': False}


class ProfileClient(base_probe.MetadataClient):
    selected_keys = PROFILE_KEYS | CONFIG_KEYS

    def __init__(self, stream):
        super().__init__(stream, routing=True)
        self.allowed = self.allowed | {(10, 1)}  # StringReference.Value, no VM execution.

    def string_value(self, object_id, limit=1024):
        data = base_probe.Reader(self.command(10, 1, object_id))
        size = data.uint()
        if size > limit:
            raise ValueError('Selected profile string exceeds size limit')
        return data.take(size).decode('utf-8')

    def map_entries(self, object_id):
        signature = self.signature(object_id)
        if signature == 'Landroid/util/ArrayMap;':
            refs = self.references(self.field(object_id, 'mArray'))
            for i in range(0, len(refs) - 1, 2):
                if any(refs[i]):
                    yield refs[i], refs[i + 1]
            return
        if signature not in {'Ljava/util/HashMap;', 'Ljava/util/LinkedHashMap;'}:
            raise ValueError('Unsupported profile metadata map')
        table = self.field(object_id, 'table')
        if not any(table):
            return
        seen, fields = set(), None
        for bucket in self.references(table):
            node = bucket
            while any(node):
                if node in seen or len(seen) >= 512:
                    raise ValueError('Profile map traversal limit')
                seen.add(node)
                if fields is None:
                    type_id = self.object_type(node)
                    fields = [self.find_field(type_id, key)[1][0] for key in ('key', 'value', 'next')]
                data = base_probe.Reader(self.command(9, 2, node + struct.pack('>I', 3) + b''.join(fields)))
                if data.uint() != 3:
                    raise ValueError('Unexpected profile map node')
                key, value, node = [self.reference_value(data) for _ in range(3)]
                yield key, value

    def selected_value(self, object_id, name):
        """Lookup a fixed allowed preference key, without scanning unrelated keys.

        HashMap's String hash selects one bounded bucket. Each lookup follows
        the current preferences map; no process/object reference is cached.
        """
        if name not in self.selected_keys:raise ValueError('Preference key is not permitted')
        signature=self.signature(object_id)
        if signature=='Landroid/util/ArrayMap;':
            for key,value in self.map_entries(object_id):
                if self.string_value(key)==name:return value
            raise ValueError('Selected preference missing')
        if signature not in {'Ljava/util/HashMap;','Ljava/util/LinkedHashMap;'}:raise ValueError('Unsupported preference map')
        table=self.field(object_id,'table');refs=self.references(table)
        if not refs or len(refs)&(len(refs)-1):raise ValueError('Unexpected map capacity')
        h=0;encoded=name.encode('utf-16-be')
        for i in range(0,len(encoded),2):h=(31*h+int.from_bytes(encoded[i:i+2],'big'))&0xffffffff
        node=refs[(h^(h>>16))&(len(refs)-1)];seen=set();fields=None
        while any(node):
            if node in seen or len(seen)>=32:raise ValueError('Selected preference bucket limit')
            seen.add(node)
            if fields is None:
                owner=self.object_type(node);fields=[self.find_field(owner,key)[1][0] for key in ('key','value','next')]
            data=base_probe.Reader(self.command(9,2,node+struct.pack('>I',3)+b''.join(fields)))
            if data.uint()!=3:raise ValueError('Unexpected selected preference reply')
            key,value,node=[self.reference_value(data) for _ in range(3)]
            if self.string_value(key)==name:return value
        raise ValueError('Selected preference missing')

    def config_value(self, object_id):
        signature = self.signature(object_id)
        if signature == 'Ljava/lang/String;':
            return self.string_value(object_id, 128)
        if signature not in {'Ljava/lang/Integer;', 'Ljava/lang/Long;', 'Ljava/lang/Boolean;'}:
            raise ValueError('Unsupported public region configuration type')
        field_id = self.find_field(self.object_type(object_id), 'value')[1][0]
        data = base_probe.Reader(self.command(9, 2, object_id + struct.pack('>I', 1) + field_id))
        if data.uint() != 1:
            raise ValueError('Unexpected public configuration field')
        tag = data.take(1)
        sizes = {b'I': 4, b'J': 8, b'Z': 1}
        if tag not in sizes:
            raise ValueError('Unexpected public configuration value')
        return data.uint(sizes[tag])

    def inspect_profiles(self):
        cache = self.static_reference('Landroid/app/ContextImpl;', 'sSharedPrefsCache')
        if not any(cache):
            raise ValueError('No loaded preference cache')
        found, identities = {}, {}
        for package, files in self.map_entries(cache):
            if self.string_value(package) != 'com.speediance.faraday':
                continue
            for file_id, preferences in self.map_entries(files):
                path = self.string_value(self.field(file_id, 'path'))
                if Path(path).name != 'FlutterSharedPreferences.xml':
                    continue
                for key_id, value_id in self.map_entries(self.field(preferences, 'mMap')):
                    key = self.string_value(key_id)
                    if key in CONFIG_KEYS:
                        found[key] = {'configuration': self.config_value(value_id)}
                        continue
                    if key not in PROFILE_KEYS:
                        continue
                    value_type = self.signature(value_id)
                    if value_type != 'Ljava/lang/String;':
                        found[key] = {'java_type': value_type, 'value_read': False}
                        continue
                    # The cache record is decoded only in memory. Never emit its raw text.
                    decoded = json.loads(self.string_value(value_id, 262144))
                    found[key] = {'schema': schema(decoded)}
                    identities[key] = project(decoded)
        return found, identities


def parse_weight_preference(value):
    prefix = 'VGhpcyBpcyB0aGUgcHJlZml4IGZvciBEb3VibGUu'
    number = value.removeprefix(prefix)
    if not re.fullmatch(r'[0-9]{1,3}(?:\.[0-9]{1,5})?', number):
        raise ValueError('Unexpected stored weight format')
    return float(number)


class WeightPreferenceClient(ProfileClient):
    selected_keys = frozenset({'flutter.powerValue', 'flutter.isLbs'})

    def inspect_weight_preference(self):
        cache = self.static_reference('Landroid/app/ContextImpl;', 'sSharedPrefsCache')
        preferences = []
        for package, files in self.map_entries(cache):
            if self.string_value(package, 240) != 'com.speediance.faraday':
                continue
            for file_id, stored in self.map_entries(files):
                path = Path(self.string_value(self.field(file_id, 'path'), 512))
                if path.name == 'FlutterSharedPreferences.xml':
                    preferences.append(stored)
        if len(preferences) != 1:
            raise ValueError('Flutter preferences are absent or ambiguous')
        stored = preferences[0]
        values = self.field(stored, 'mMap')
        power = self.selected_value(values, 'flutter.powerValue')
        units = self.selected_value(values, 'flutter.isLbs')
        if self.signature(power) != 'Ljava/lang/String;' or self.signature(units) != 'Ljava/lang/Boolean;':
            raise ValueError('Unexpected weight preference types')
        weight = parse_weight_preference(self.string_value(power, 128))
        lbs = self.config_value(units)
        if lbs not in (0, 1):
            raise ValueError('Unexpected stored weight unit')
        if (self.field(stored, 'mMap') != values
                or self.selected_value(values, 'flutter.powerValue') != power
                or self.selected_value(values, 'flutter.isLbs') != units):
            raise ValueError('Weight preferences changed during the read')
        return {'source': 'speediance_app_preference_cache', 'stored_main_weight': weight,
                'stored_unit': 'lbs' if lbs else 'kg', 'controller_setpoint_verified': False}


def read_weight_preference(transport):
    def read(*args):
        result = transport.shell(list(args), timeout=5, limit=2000)
        if result.returncode:
            raise ValueError('Device metadata unavailable')
        return result.stdout.strip()

    if not read('id').startswith(b'uid=2000(shell)'):
        raise ValueError('Existing non-root ADB shell required')
    pid = read('pidof', 'com.speediance.faraday')
    if not re.fullmatch(rb'[1-9][0-9]{0,7}', pid):
        raise ValueError('Exactly one running Speediance process required')
    with transport.open('jdwp:' + pid.decode('ascii'), timeout=3) as stream:
        stream.settimeout(3)
        client = WeightPreferenceClient(stream)
        report = client.inspect_weight_preference()
        report['commands'] = len(client.commands)
    if read('pidof', 'com.speediance.faraday') != pid:
        raise ValueError('Speediance process changed during the read')
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True)
    p.add_argument('--adb', default=str(Path.home() / 'Library/Android/sdk/platform-tools/adb'))
    p.add_argument('--private-output', type=Path, help='Optional filtered identities; never raw cache or credentials')
    p.add_argument('--weight-preference', action='store_true', help='Read only the stored main weight and unit')
    args = p.parse_args()
    if args.weight_preference:
        if args.private_output:
            p.error('--weight-preference and --private-output are mutually exclusive')
        from adb_server import AdbServer

        print(json.dumps(read_weight_preference(AdbServer(args.serial)), ensure_ascii=False))
        return
    command = [args.adb, '-s', args.serial]

    def adb(*parts):
        return subprocess.check_output(command + list(parts), text=True, timeout=10).strip()

    if not adb('shell', 'id').startswith('uid=2000(shell)'):
        raise SystemExit('Existing non-root ADB shell required')
    pid = adb('shell', 'pidof', 'com.speediance.faraday')
    if not pid.isdigit():
        raise SystemExit('Exactly one running Speediance process required')
    port = adb('forward', 'tcp:0', 'jdwp:' + pid)
    try:
        with socket.create_connection(('127.0.0.1', int(port)), timeout=3) as stream:
            stream.settimeout(3)
            client = ProfileClient(stream)
            records, identities = client.inspect_profiles()
            if args.private_output:
                args.private_output.parent.mkdir(parents=True, exist_ok=True)
                fd = os.open(args.private_output, os.O_CREAT | os.O_WRONLY | os.O_TRUNC, 0o600)
                os.fchmod(fd, 0o600)
                with os.fdopen(fd, 'w') as f:
                    json.dump(identities, f, ensure_ascii=False, indent=2)
            print(json.dumps({'profile_cache': records, 'identity_status': identity_status(identities, records),
                              'commands': len(client.commands),
                              'method_invocations': False, 'field_writes': False,
                              'thread_suspensions': False, 'root_used': False}, ensure_ascii=False))
    finally:
        adb('forward', '--remove', 'tcp:' + port)


if __name__ == '__main__':
    main()
