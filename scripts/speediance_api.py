#!/usr/bin/env python3
"""Bounded, GET-only Speediance profile reader. No tokens or raw responses are logged.

Uses the public web-client request format; signing material is loaded into memory from
an integrity-pinned public asset, never bundled. Device-session bootstrap requires the
existing authorized non-root ADB/JDWP access and an explicit CLI flag.
"""
import argparse
import base64
from dataclasses import dataclass, field
from datetime import date, datetime, timezone
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import secrets
import socket
import string
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from zoneinfo import ZoneInfo

ASSET_URL = 'https://eurvip.speediance.com/memberWeb/static/js/0.a4d10f71337af6c5ee4e.js'
ASSET_SHA256 = '73802b51d956b64a39c0c4802e71544fb346c85ef3247241a1d57bfb76bf1c74'
READ_PATHS = frozenset({'/app/userinfo/info', '/app/actionLibraryGroup/page',
                        '/mobile/muscleLoad/detail', '/mobile/userHealth/recovery/detailByDate'})
# Reconstructed from 3.14.01 getStatus branches, enum objects and DE/EN labels.
# Wire values differ from enum ordinals; "optimal" is labelled "Recovering".
MUSCLE_STATES = {
    1: ('inactive', 'inactive', 'Inaktiv'),
    2: ('inactiveWarning', 'inactive_warning', 'Inaktivitätswarnung'),
    3: ('ready', 'ready', 'Bereit'),
    4: ('optimal', 'recovering', 'Erholung'),
    5: ('overload', 'overload', 'Überlastung'),
}


class ApiReadError(RuntimeError):
    def __init__(self, reason, *, http_status=None, code=None):
        super().__init__(reason)
        self.http_status, self.code = http_status, code


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


@dataclass(frozen=True)
class WebConfig:
    appid: str
    version: str
    signing_material: str = field(repr=False)

    @classmethod
    def parse(cls, blob):
        if hashlib.sha256(blob).hexdigest() != ASSET_SHA256:
            raise ApiReadError('Public client asset changed; review its contract before continuing')
        text = blob.decode('utf-8')
        found = re.search(r'var s="([^"]+)",u="([^"]+)",a=(\[[^\]]+\])', text)
        if not found:
            raise ApiReadError('Unsupported public client configuration')
        parts = json.loads(found[3])
        if len(parts) != 3 or not all(isinstance(v, str) for v in parts):
            raise ApiReadError('Unsupported public client configuration')
        def decode(value):
            return base64.b64decode(value.replace('_', ''), validate=True).decode('ascii')[::-1]
        return cls(found[1], found[2], decode(parts[2]) + decode(parts[0]) + decode(parts[1]))

    @classmethod
    def download(cls):
        opener = urllib.request.build_opener(NoRedirect())
        try:
            with opener.open(ASSET_URL, timeout=15) as response:
                blob = response.read(500001)
            if len(blob) > 500000:
                raise ApiReadError('Public client asset exceeds limit')
            return cls.parse(blob)
        except (urllib.error.URLError, ValueError, UnicodeError, TimeoutError):
            raise ApiReadError('Public client configuration could not be loaded') from None

    def signature(self, path, params, timestamp, nonce):
        query = '&'.join(key + '=' + str(params[key]) for key in sorted(params))
        material = self.appid + self.version + '/api' + path + timestamp + nonce + query + self.signing_material
        return hashlib.md5(material.encode('utf-8')).hexdigest().upper()


@dataclass(frozen=True)
class AccountSession:
    server_type: int
    app_user_id: int
    token: str = field(repr=False)

    def __post_init__(self):
        if type(self.server_type) is not int or self.server_type != 10:
            raise ApiReadError('Only the verified serverType 10 endpoint is supported')
        if type(self.app_user_id) is not int or self.app_user_id <= 0:
            raise ApiReadError('Invalid account identity')
        if not isinstance(self.token, str) or not self.token or '\r' in self.token or '\n' in self.token:
            raise ApiReadError('Invalid session credential')


def validate_read(path, params):
    if path not in READ_PATHS:
        raise ApiReadError('Endpoint is outside the profile-read allowlist')
    if path == '/app/actionLibraryGroup/page':
        if set(params) != {'pageNo', 'pageSize'} or any(type(v) is not int for v in params.values()):
            raise ApiReadError('Invalid catalog pagination')
        if not 1 <= params['pageNo'] <= 100 or not 1 <= params['pageSize'] <= 200:
            raise ApiReadError('Catalog pagination exceeds limits')
    elif path == '/mobile/userHealth/recovery/detailByDate':
        if set(params) != {'dateStr'} or not isinstance(params['dateStr'], str):
            raise ApiReadError('An explicit dateStr is required')
        try:
            if date.fromisoformat(params['dateStr']).isoformat() != params['dateStr']:
                raise ValueError()
        except ValueError:
            raise ApiReadError('Invalid health-data date') from None
    elif params:
        raise ApiReadError('Unexpected account query parameters')


class ProfileApi:
    def __init__(self, config, session, opener=None):
        self.config, self.session = config, session
        self.opener = opener or urllib.request.build_opener(NoRedirect())
        self.verified = False
        self.requests = 0

    def get(self, path, params=None):
        params = dict(params or {})
        validate_read(path, params)
        if path != '/app/userinfo/info' and not self.verified:
            raise ApiReadError('Verify the account before reading profile data')
        if self.requests >= 100:
            raise ApiReadError('Read request budget exceeded')
        timestamp = str(int(time.time() * 1000))
        nonce = ''.join(secrets.choice(string.ascii_letters + string.digits) for _ in range(12))
        headers = {'APP_TYPE': 'WEB', 'appid': self.config.appid, 'versioncode': self.config.version,
                   'Token': self.session.token, 'App_user_id': str(self.session.app_user_id),
                   'timestamp': timestamp, 'nonce': nonce,
                   'sign': self.config.signature(path, params, timestamp, nonce),
                   'Accept': 'application/json', 'Accept-Language': 'de',
                   'timezone': 'Europe/Berlin',
                   'utc_offset': datetime.now(ZoneInfo('Europe/Berlin')).strftime('%z'),
                   'User-Agent': 'MonsterCompanion-profile-reader/0.1'}
        url = 'https://euapi.speediance.com/api' + path
        if params:
            url += '?' + urllib.parse.urlencode(params)
        self.requests += 1
        try:
            with self.opener.open(urllib.request.Request(url, headers=headers, method='GET'), timeout=15) as response:
                body = response.read(2000001)
                if len(body) > 2000000:
                    raise ApiReadError('Profile response exceeds limit')
                document = json.loads(body)
        except urllib.error.HTTPError as error:
            raise ApiReadError('HTTP read rejected', http_status=error.code) from None
        except (urllib.error.URLError, ValueError, UnicodeError, TimeoutError):
            raise ApiReadError('Profile response unavailable or invalid') from None
        code = document.get('code') if isinstance(document, dict) else None
        if type(code) is not int or code != 0:
            raise ApiReadError('Speediance rejected the read request', code=code if type(code) is int else None)
        return document

    def verify_account(self):
        self.verified = False
        data = self.get('/app/userinfo/info').get('data')
        if not isinstance(data, dict) or type(data.get('appUserId')) is not int or data['appUserId'] != self.session.app_user_id:
            raise ApiReadError('Returned account does not match the selected profile')
        self.verified = True

    def catalog(self):
        records, expected_total, seen = [], None, set()
        for page in range(1, 101):
            envelope = self.get('/app/actionLibraryGroup/page', {'pageNo': page, 'pageSize': 200})
            rows, total = envelope.get('data'), envelope.get('total')
            if (not isinstance(rows, list) or type(total) is not int or total < 0
                    or type(envelope.get('page')) is not int or envelope['page'] != page):
                raise ApiReadError('Unsupported catalog pagination response')
            if expected_total is None:
                expected_total = total
            if total != expected_total:
                raise ApiReadError('Catalog changed during pagination')
            for row in rows:
                key = row.get('id') if isinstance(row, dict) else None
                if type(key) is not int or key <= 0 or key in seen:
                    raise ApiReadError('Duplicate or invalid catalog movement')
                seen.add(key)
                records.append(row)
            if len(records) == total:
                return records
            if not rows or len(records) > total:
                raise ApiReadError('Incomplete catalog; do not assume an empty blacklist')
        raise ApiReadError('Catalog exceeds pagination limit')

    def context(self, day):
        self.verify_account()
        context = {'server_type': self.session.server_type, 'app_user_id': self.session.app_user_id,
                   'requested_summary_date': day,
                   'account_verified': True, 'planning_ready': False,
                   'injury_restrictions': {'status': 'unknown', 'reason': 'No verified injury-specific read contract'}}
        names = {}
        try:
            rows = self.catalog()
            context['blacklist'] = project_blacklist(rows)
            for row in rows:
                for field_name in ('mainMuscleGroupList', 'auxiliaryMuscleGroupList'):
                    for group in row.get(field_name) or []:
                        if isinstance(group, dict) and group.get('configId') is not None:
                            names[str(group['configId'])] = group.get('muscleGroupName')
        except ApiReadError as error:
            context['blacklist'] = unavailable(error)
        try:
            # Native client sends no date here; dateStr (even invalid) is ignored.
            detail = self.get('/mobile/muscleLoad/detail').get('data')
            summary = self.get('/mobile/userHealth/recovery/detailByDate', {'dateStr': day}).get('data')
            context['muscle_freshness'] = project_muscles(detail, summary, names)
            context['muscle_freshness']['summary_requested_date'] = day
        except ApiReadError as error:
            context['muscle_freshness'] = unavailable(error)
        context['fetched_at'] = datetime.now(timezone.utc).isoformat()
        return context


def unavailable(error):
    return {'status': 'error', 'reason': str(error), 'http_status': error.http_status, 'code': error.code}


def flag(value):
    if type(value) is bool:
        return value
    if type(value) is int and value in (0, 1):
        return value == 1
    raise ApiReadError('Missing or unknown preference flag')


def project_blacklist(rows):
    blocked = []
    for row in rows:
        if flag(row.get('isPreferenceBlacklist')):
            blocked.append({'movement_id': row['id'], 'title': row.get('title')})
    return {'status': 'available', 'complete_for_returned_catalog': True,
            'catalog_movements': len(rows), 'movements': blocked,
            'scope': 'current catalog; hidden or removed movements not independently enumerated'}


def project_muscles(detail, summary, names):
    if not isinstance(detail, list) or not isinstance(summary, dict) or not isinstance(summary.get('muscleLoadResp'), dict):
        raise ApiReadError('Unsupported muscle-state response')
    muscles, seen = [], set()
    for group in detail:
        if not isinstance(group, dict) or not isinstance(group.get('muscleDetailList'), list):
            raise ApiReadError('Incomplete muscle group')
        for item in group['muscleDetailList']:
            if not isinstance(item, dict):
                raise ApiReadError('Invalid muscle-state record')
            key, status = item.get('muscleGroupConfigId'), item.get('muscleLoadStatus')
            if type(key) is not int or key <= 0 or type(status) is not int or status < 0 or key in seen:
                raise ApiReadError('Invalid or ambiguous muscle-state identity')
            seen.add(key)
            symbol, state, label = MUSCLE_STATES.get(status, (None, 'unknown', 'Unbekannt'))
            muscles.append({'muscle_config_id': key, 'name': names.get(str(key)), 'raw_status': status,
                            'manufacturer_symbol': symbol, 'state': state, 'label_de': label})
    if not muscles:
        raise ApiReadError('No individual muscle states returned')
    metrics = summary['muscleLoadResp']
    if metrics and (type(metrics.get('muscleGroupNum')) is not int or len(muscles) != metrics['muscleGroupNum']):
        raise ApiReadError('Muscle detail and summary counts disagree')
    return {'status': 'available', 'muscles': muscles,
            'summary_status': 'available' if metrics else 'unknown',
            'summary': {key: metrics.get(key) for key in ('muscleLoadFtNum', 'muscleGroupNum', 'muscleLoadScore')} if metrics else None,
            'status_code_mapping': 'native 3.14.01 branches and DE/EN labels; unknown codes stay unknown',
            'time_basis': 'undated_server_snapshot', 'freshness_status': 'unknown',
            'as_of': None, 'source_updated_at': None,
            'planning_usable': False}


def load_device_sessions(adb, serial):
    spec = importlib.util.spec_from_file_location('profile_cache', Path(__file__).with_name('probe-profile-cache.py'))
    cache = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(cache)
    base = [adb, '-s', serial]
    def call(*args):
        return subprocess.check_output(base + list(args), text=True, timeout=10).strip()
    if not call('shell', 'id').startswith('uid=2000(shell)'):
        raise ApiReadError('Existing non-root ADB shell required')
    pid = call('shell', 'pidof', 'com.speediance.faraday')
    if not pid.isdigit():
        raise ApiReadError('Exactly one running Speediance process required')
    port = call('forward', 'tcp:0', 'jdwp:' + pid)
    try:
        with socket.create_connection(('127.0.0.1', int(port)), timeout=3) as stream:
            stream.settimeout(3)
            client = cache.ProfileClient(stream)
            outer = client.static_reference('Landroid/app/ContextImpl;', 'sSharedPrefsCache')
            profiles, active = None, None
            for package, files in client.map_entries(outer):
                if client.string_value(package) != 'com.speediance.faraday':
                    continue
                for file_id, preferences in client.map_entries(files):
                    if Path(client.string_value(client.field(file_id, 'path'))).name != 'FlutterSharedPreferences.xml':
                        continue
                    for key_id, value_id in client.map_entries(client.field(preferences, 'mMap')):
                        key = client.string_value(key_id)
                        if key not in ('flutter.users', 'flutter.HealthUserInfo'):
                            continue
                        value = json.loads(client.string_value(value_id, 262144))
                        if key == 'flutter.users':
                            profiles = value
                        else:
                            active = value.get('appUserId')
            if not isinstance(profiles, list) or not 1 <= len(profiles) <= 16:
                raise ApiReadError('Unsupported cached session list')
            sessions = [AccountSession(item.get('serverType'), item.get('appUserId'), item.get('token')) for item in profiles]
            keys = {(s.server_type, s.app_user_id) for s in sessions}
            if len(keys) != len(sessions) or sum(s.app_user_id == active for s in sessions) != 1:
                raise ApiReadError('Ambiguous cached account binding')
            return sessions, active
    finally:
        call('forward', '--remove', 'tcp:' + port)


def write_private(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_CREAT | os.O_WRONLY | os.O_TRUNC, 0o600)
    os.fchmod(fd, 0o600)
    with os.fdopen(fd, 'w') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--adb', default=str(Path.home() / 'Library/Android/sdk/platform-tools/adb'))
    parser.add_argument('--use-device-sessions', action='store_true', required=True,
                        help='Explicitly authorize RAM-only use of stored sessions for manufacturer GET reads')
    parser.add_argument('--all-profiles', action='store_true')
    parser.add_argument('--date', required=True, help='Explicit local date, YYYY-MM-DD')
    parser.add_argument('--output-dir', type=Path, help='Optional private per-profile context files, never credentials')
    args = parser.parse_args()
    validate_read('/mobile/userHealth/recovery/detailByDate', {'dateStr': args.date})
    config = WebConfig.download()  # Validate the public protocol before loading credentials.
    sessions, active = load_device_sessions(args.adb, args.serial)
    reports = []
    for slot, session in enumerate(sessions):
        if not args.all_profiles and session.app_user_id != active:
            continue
        client = ProfileApi(config, session)
        try:
            context = client.context(args.date)
            if args.output_dir:
                key = hashlib.sha256(f'{session.server_type}:{session.app_user_id}'.encode()).hexdigest()[:16]
                write_private(args.output_dir / (key + '.json'), context)
            blacklist, muscles = context['blacklist'], context['muscle_freshness']
            reports.append({'slot': slot, 'account_verified': True, 'requests': client.requests,
                            'blacklist_status': blacklist['status'],
                            'catalog_movements': blacklist.get('catalog_movements'),
                            'blacklisted_movements': len(blacklist.get('movements', [])) if blacklist['status'] == 'available' else None,
                            'muscle_status': muscles['status'],
                            'muscle_groups_read': len(muscles.get('muscles', [])) if muscles['status'] == 'available' else None,
                            'injury_restrictions_status': context['injury_restrictions']['status'],
                            'planning_ready': context['planning_ready']})
        except ApiReadError as error:
            reports.append({'slot': slot, 'account_verified': False, 'error': unavailable(error)})
    print(json.dumps(reports, ensure_ascii=False))


if __name__ == '__main__':
    main()
