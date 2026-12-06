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
                        '/mobile/muscleLoad/detail', '/mobile/userHealth/recovery/detailByDate',
                        '/app/userInjuryMuscleLimit/list',
                        '/app/userInjuryMuscleLimit/getInjuryHistoryText',
                        '/app/v3/report/userTrainingDataRecord',
                        '/app/report/userActionTrainingHistory',
                        '/app/userActionLibraryAdditionWeight/list',
                        '/app/userOneRepMax/getUserActionVbtGroupByActionLibraryIds',
                        '/app/actionLibraryGroup/search',
                        '/app/actionLibraryGroup/list',
                        '/app/v4/customTrainingTemplate/page',
                        '/app/v3/customTrainingTemplate/detailByCode',
                        '/app/v4/trainingCalendar/month',
                        '/app/v4/trainingCalendar/dayDataWithTrainingGoal'})
INJURY_READS = {
    'body_exclusions': '/app/userInjuryMuscleLimit/list',
    'other_discomfort': '/app/userInjuryMuscleLimit/getInjuryHistoryText',
}
# Reconstructed from 3.14.01 getStatus branches, enum objects and DE/EN labels.
# Wire values differ from enum ordinals; "optimal" is labelled "Recovering".
MUSCLE_STATES = {
    1: ('inactive', 'inactive', 'Inaktiv'),
    2: ('inactiveWarning', 'inactive_warning', 'Inaktivitätswarnung'),
    3: ('ready', 'ready', 'Bereit'),
    4: ('optimal', 'recovering', 'Erholung'),
    5: ('overload', 'overload', 'Überlastung'),
}
BODY_REGION_NAMES = {11: 'Brust', 12: 'Schultern', 13: 'Rücken', 14: 'Gesäß',
                     15: 'Beine', 16: 'Arme', 17: 'Bauch', 18: 'Ganzkörper'}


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

    def signature(self, path, params, timestamp, nonce, body_text=''):
        query = '&'.join(key + '=' + str(params[key]) for key in sorted(params))
        material = self.appid + self.version + '/api' + path + timestamp + nonce + query + body_text + self.signing_material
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
    group_detail=bool(re.fullmatch(r'/app/actionLibraryGroup/[1-9][0-9]{0,20}',path))
    if path not in READ_PATHS and not group_detail:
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
    elif path == '/app/report/userActionTrainingHistory':
        ids=params.get('actionLibraryGroupIdList')
        if set(params)!={'actionLibraryGroupIdList'} or not isinstance(ids,str) or not re.fullmatch(r'[1-9][0-9]{0,20}(?:,[1-9][0-9]{0,20}){0,15}',ids) or len(set(ids.split(',')))!=len(ids.split(',')):
            raise ApiReadError('Explicit bounded history movement groups required')
    elif path in ('/app/userOneRepMax/getUserActionVbtGroupByActionLibraryIds','/app/userActionLibraryAdditionWeight/list'):
        ids=params.get('actionLibraryIds')
        if set(params)!={'actionLibraryIds'} or not isinstance(ids,str) or not re.fullmatch(r'[1-9][0-9]{0,20}(?:,[1-9][0-9]{0,20}){0,15}',ids) or len(set(ids.split(',')))!=len(ids.split(',')):
            raise ApiReadError('Explicit bounded movement variant IDs required')
    elif path == '/app/actionLibraryGroup/search':
        if set(params)!={'pageNo','pageSize','name'} or type(params['pageNo']) is not int or params['pageNo']!=1 or type(params['pageSize']) is not int or not 1<=params['pageSize']<=20 or not isinstance(params['name'],str) or not 1<=len(params['name'])<=200:
            raise ApiReadError('Explicit bounded exercise search required')
    elif path == '/app/actionLibraryGroup/list':
        ids=params.get('ids')
        if set(params)!={'ids'} or not isinstance(ids,str) or not re.fullmatch(r'[1-9][0-9]{0,20}(?:,[1-9][0-9]{0,20}){0,15}',ids) or len(set(ids.split(',')))!=len(ids.split(',')):
            raise ApiReadError('Explicit bounded movement group IDs required')
    elif path == '/app/v4/customTrainingTemplate/page':
        if set(params)!={'pageNo','pageSize'} or any(type(v) is not int for v in params.values()) or not 1<=params['pageNo']<=100 or not 1<=params['pageSize']<=100:
            raise ApiReadError('Explicit bounded template pagination required')
    elif path == '/app/v3/customTrainingTemplate/detailByCode':
        if set(params) not in ({'code'},{'code','weightUnit'}) or not isinstance(params['code'],str) or not re.fullmatch(r'[A-Za-z0-9._-]{1,128}',params['code']) or ('weightUnit' in params and (type(params['weightUnit']) is not int or params['weightUnit'] not in (0,1))):
            raise ApiReadError('Exact manufacturer template code required')
    elif path == '/app/v4/trainingCalendar/month':
        month=params.get('date')
        if set(params)!={'date'} or not isinstance(month,str) or not re.fullmatch(r'[0-9]{4}-[0-9]{2}',month):
            raise ApiReadError('An explicit calendar month YYYY-MM is required')
        try:date.fromisoformat(month+'-01')
        except ValueError:raise ApiReadError('Invalid calendar month') from None
    elif path == '/app/v4/trainingCalendar/dayDataWithTrainingGoal':
        day=params.get('dateStr')
        # The installed Gym client hardcodes integer 1 (Smi 2), not a mobile enum guess.
        if set(params)!={'dateStr','deviceType'} or type(params['deviceType']) is not int or params['deviceType']!=1 or not isinstance(day,str):
            raise ApiReadError('Explicit calendar day and verified Gym deviceType required')
        try:
            if date.fromisoformat(day).isoformat()!=day:raise ValueError()
        except ValueError:raise ApiReadError('Invalid calendar day') from None
    elif path == '/app/v3/report/userTrainingDataRecord':
        if set(params)!={'startDate','endDate','trainTypes'} or params['trainTypes']!='':
            raise ApiReadError('Explicit bounded history window and unfiltered trainTypes required')
        try:
            start,end=date.fromisoformat(params['startDate']),date.fromisoformat(params['endDate'])
            if start.isoformat()!=params['startDate'] or end.isoformat()!=params['endDate'] or not 0<=(end-start).days<=30:raise ValueError()
        except (ValueError,TypeError):raise ApiReadError('Invalid training history window') from None
    elif params:
        raise ApiReadError('Unexpected account query parameters')


CALENDAR_ENTRY_FIELDS = frozenset({
    'code','templateId','templateReservationId','courseReservationId','courseId','courseCode',
    'deviceType','isTemporary','isReservation','isFinish','title','courseTitle','durationMinute',
    'courseDurationMinute','trainingPlanType','trainingDayType','trainingId','trainingInfoType',
    'type','sourceId','sourceType',
})


def project_calendar(data, *, month):
    """Keep only reconstructed calendar fields; unknown shapes are not an empty calendar."""
    days=data if month else [data]
    if not isinstance(days,list) or (not month and not isinstance(data,dict)):
        return {'status':'unsupported_shape'}
    result=[]
    for item in days:
        date_key='date' if month else 'dateStr'
        if not isinstance(item,dict) or not isinstance(item.get(date_key),str) or not isinstance(item.get('trainingPlanList'),list):
            return {'status':'unsupported_shape'}
        entries=[]
        for entry in item['trainingPlanList']:
            if not isinstance(entry,dict):return {'status':'unsupported_shape'}
            selected={}
            for key in CALENDAR_ENTRY_FIELDS & entry.keys():
                value=entry[key]
                if value is not None and type(value) not in (int,bool,str):return {'status':'unsupported_field_type'}
                if isinstance(value,str) and len(value)>1024:return {'status':'unsupported_field_size'}
                selected[key]=value
            if not selected:return {'status':'unsupported_entry_shape'}
            entries.append(selected)
        result.append({date_key:item[date_key],'trainingPlanList':entries})
    return {'status':'recognized_model_shape','days':result,'entry_semantics_verified':False}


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

    def calendar(self, day):
        """Read both calendar views for the same freshly verified session; no booking claim."""
        validate_read('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':day,'deviceType':1})
        self.verify_account()
        month=self.get('/app/v4/trainingCalendar/month',{'date':day[:7]})
        daily=self.get('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':day,'deviceType':1})
        return {'schema_version':1,'server_type':self.session.server_type,'app_user_id':self.session.app_user_id,
                'account_verified':True,'requested_date':day,'timezone':'Europe/Berlin',
                'month_data':project_calendar(month.get('data'),month=True),
                'day_data':project_calendar(daily.get('data'),month=False),
                'calendar_written':False,'reservation_verified':False,'response_semantics_live_verified':False}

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

    def context(self, day, *, include_catalog=False):
        self.verify_account()
        context = {'server_type': self.session.server_type, 'app_user_id': self.session.app_user_id,
                   'requested_summary_date': day,
                   'account_verified': True, 'planning_ready': False}
        names, muscle_index = {}, {}
        try:
            rows = self.catalog()
        except ApiReadError as error:
            context['blacklist'] = unavailable(error)
        else:
            if include_catalog:
                context['exercise_catalog'] = planner_catalog(rows)
            try:
                context['blacklist'] = project_blacklist(rows)
            except ApiReadError as error:
                context['blacklist'] = unavailable(error)
            try:
                muscle_index = catalog_muscles(rows)
                names = {str(key): meta['name'] for key, meta in muscle_index.items()}
                context['muscle_catalog_names']=names
            except ApiReadError as error:
                context['muscle_mapping'] = unavailable(error)
        context['injury_restrictions'] = self.read_injuries(muscle_index)
        try:
            # Native client sends no date here; dateStr (even invalid) is ignored.
            detail = self.get('/mobile/muscleLoad/detail').get('data')
            summary = self.get('/mobile/userHealth/recovery/detailByDate', {'dateStr': day}).get('data')
            context['muscle_freshness'] = project_muscles(detail, summary, names)
            context['muscle_freshness']['summary_requested_date'] = day
        except ApiReadError as error:
            context['muscle_freshness'] = unavailable(error)
        try:
            from datetime import timedelta
            from training_context import project_history
            end=date.fromisoformat(day);start=end-timedelta(days=30)
            data=self.get('/app/v3/report/userTrainingDataRecord',{'startDate':start.isoformat(),'endDate':end.isoformat(),'trainTypes':''}).get('data')
            context['training_history']=project_history(data,start.isoformat(),end.isoformat())
        except ApiReadError as error:
            context['training_history']=unavailable(error)
        context['fetched_at'] = datetime.now(timezone.utc).isoformat()
        return context

    def read_injuries(self, muscle_index=None):
        if not self.verified:
            raise ApiReadError('Verify the account before reading profile data')
        sources = {}
        for name, path in INJURY_READS.items():
            try:
                data = self.get(path).get('data')
                owner_check = check_response_owners(data, self.session.app_user_id)
                value = (project_body_exclusions(data, muscle_index or {}) if name == 'body_exclusions'
                         else project_injury_history(data))
                value.update(source=path, response_owner_check=owner_check)
                sources[name] = value
            except ApiReadError as error:
                sources[name] = unavailable(error)
        ok = sum(v['status'] == 'available' for v in sources.values())
        return {'status': 'available' if ok == 2 else 'partial' if ok else 'error', **sources,
                'binding': 'verified_session; response owner IDs checked when supplied',
                'fetched_at': datetime.now(timezone.utc).isoformat(), 'planning_usable': False}

    def probe_injuries(self):
        """Explicit diagnostic only: response shapes, never personal field values.

        Paths recovered from the signed mobile 4.25.01 package. Do not treat
        an HTTP success or an empty response as a verified absence of injury.
        """
        self.verify_account()
        sources = {}
        for name, path in INJURY_READS.items():
            try:
                document = self.get(path)
                data = document.get('data')
                owner_check = check_response_owners(data, self.session.app_user_id)
                sources[name] = {'status': 'response_received', 'path': path,
                                 'response_owner_check': owner_check,
                                 'schema': value_free_schema(data)}
            except ApiReadError as error:
                sources[name] = unavailable(error)
        return {'account_verified': True, 'sources': sources,
                'contract_status': 'pending_response_validation',
                'planning_ready': False}


def check_response_owners(data, expected):
    """Check explicit owner fields, keeping session binding distinct from response proof."""
    pending, count, visited = [(data, 0)], 0, 0
    while pending:
        value, depth = pending.pop()
        visited += 1
        if depth > 12 or visited > 10000:
            raise ApiReadError('Injury response exceeds owner-check limits')
        if isinstance(value, dict):
            for key, child in value.items():
                if key in ('appUserId', 'app_user_id', 'userId') and child is not None:
                    if not (type(child) is int or isinstance(child, str) and child.isdecimal()):
                        raise ApiReadError('Unsupported response owner identity')
                    if int(child) != expected:
                        raise ApiReadError('Injury response belongs to a different account')
                    count += 1
                pending.append((child, depth + 1))
        elif isinstance(value, list):
            pending.extend((child, depth + 1) for child in value)
    return 'matches' if count else 'not_supplied'


def value_free_schema(value, depth=0):
    """Bounded schema; discard clinical text, IDs and credentials, including dynamic keys."""
    if depth > 6:
        return 'depth_limit'
    if isinstance(value, dict):
        result = {}
        for key, child in list(value.items())[:50]:
            label = key if isinstance(key, str) and re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]{0,63}', key) else '<dynamic-key>'
            result[label] = value_free_schema(child, depth + 1)
        return result
    if isinstance(value, list):
        samples = []
        for child in value[:20]:
            shape = value_free_schema(child, depth + 1)
            if shape not in samples:
                samples.append(shape)
            if len(samples) >= 5:
                break
        return {'type': 'list', 'length': len(value), 'sample_schemas': samples}
    return type(value).__name__


def catalog_muscles(rows):
    result = {}
    for row in rows:
        for field_name in ('mainMuscleGroupList', 'auxiliaryMuscleGroupList'):
            groups = row.get(field_name) or []
            if not isinstance(groups, list):
                raise ApiReadError('Unsupported catalog muscle metadata')
            for group in groups:
                if not isinstance(group, dict):
                    raise ApiReadError('Unsupported catalog muscle metadata')
                key, part = group.get('configId'), group.get('trainingPartId2')
                if key is None:
                    continue
                if not (type(key) is int or isinstance(key, str) and key.isdecimal()) or int(key) <= 0:
                    raise ApiReadError('Invalid catalog muscle configuration ID')
                if type(part) is not int:
                    raise ApiReadError('Missing catalog body-region identity')
                if group.get('muscleGroupName') is not None and not isinstance(group['muscleGroupName'], str):
                    raise ApiReadError('Unsupported catalog muscle name')
                key = int(key)
                if key in result and result[key]['training_part_id'] != part:
                    raise ApiReadError('Conflicting muscle-to-region mapping')
                result[key] = {'name': group.get('muscleGroupName'), 'training_part_id': part}
    return result


def planner_catalog(rows):
    """Minimal planning metadata; exclude weights, training history and preferences."""
    def ids(groups):
        if not isinstance(groups, list):
            return None
        result = set()
        for group in groups:
            value = group.get('configId') if isinstance(group, dict) else None
            if not (type(value) is int or isinstance(value, str) and value.isdecimal()) or int(value) <= 0:
                return None
            result.add(int(value))
        return sorted(result)
    result = []
    for row in rows:
        main, auxiliary = ids(row.get('mainMuscleGroupList')), ids(row.get('auxiliaryMuscleGroupList'))
        result.append({'movement_id': row['id'], 'title': row.get('title'),
                       'main_muscle_ids': main, 'auxiliary_muscle_ids': auxiliary,
                       'metadata_complete': bool(main) and auxiliary is not None,
                       'training_part_id': row.get('trainingPartId2') if type(row.get('trainingPartId2')) is int else None,
                       'accessories': [int(x) for x in row['accessories'].split(',')] if isinstance(row.get('accessories'),str) and all(x.isdecimal() and int(x)>0 for x in row['accessories'].split(',')) else [],
                       'accessories_known': isinstance(row.get('accessories'),str) and (row['accessories']=='' or all(x.isdecimal() and int(x)>0 for x in row['accessories'].split(',')))})
    return result


def project_body_exclusions(data, muscle_index):
    if not isinstance(data, list) or not data:
        raise ApiReadError('No injury selection catalog returned; do not assume no exclusions')
    seen, selected, groups, unmapped = set(), [], {}, []
    for item in data:
        if not isinstance(item, dict):
            raise ApiReadError('Unsupported injury selection record')
        key, chosen = item.get('muscleConfigId'), item.get('selected')
        if type(key) is not int or key <= 0 or key in seen or type(chosen) is not bool:
            raise ApiReadError('Invalid, duplicate or missing injury selection flag')
        if item.get('name') is not None and not isinstance(item['name'], str):
            raise ApiReadError('Unsupported injury selection name')
        seen.add(key)
        meta = muscle_index.get(key, {})
        part = meta.get('training_part_id')
        if type(part) is int:
            groups.setdefault(part, {'all': [], 'selected': []})['all'].append(key)
            if chosen:
                groups[part]['selected'].append(key)
        if chosen:
            selected.append({'muscle_config_id': key, 'name': meta.get('name') or item.get('name'),
                             'source_name': item.get('name'), 'training_part_id': part})
            if type(part) is not int:
                unmapped.append(key)
    regions = [{'training_part_id': part, 'name_de': BODY_REGION_NAMES.get(part),
                'excluded_muscle_ids': sorted(group['selected']),
                'all_returned_region_muscles_selected': len(group['selected']) == len(group['all'])}
               for part, group in sorted(groups.items()) if group['selected']]
    return {'status': 'available', 'catalog_muscles': len(seen),
            'complete_for_returned_selection_catalog': True,
            'excluded_muscles': selected, 'body_regions': regions,
            'unmapped_selected_muscle_ids': unmapped,
            'source_updated_at': None,
            'scope': 'explicit selected muscle IDs; partial regions are not expanded'}


def project_injury_history(data):
    if not isinstance(data, dict) or not isinstance(data.get('injuryHistory'), str):
        raise ApiReadError('Missing complaint text; do not assume an empty history')
    show, updated, timestamp = data.get('showInjury'), data.get('updateSuccess'), data.get('timestamp')
    if type(show) is not int or type(updated) is not bool:
        raise ApiReadError('Missing or unsupported injury history status flags')
    updated_at = None
    if timestamp is not None and not (type(timestamp) is int and timestamp == 0):
        if type(timestamp) is not int or not 946684800 <= timestamp <= 4102444800:
            raise ApiReadError('Unsupported injury history timestamp; expected epoch seconds')
        updated_at = datetime.fromtimestamp(timestamp, timezone.utc).isoformat()
    return {'status': 'available', 'text': data['injuryHistory'],
            'text_present': bool(data['injuryHistory'].strip()),
            'source_updated_at': updated_at, 'raw_timestamp': timestamp,
            'raw_show_injury': show, 'raw_update_success': updated,
            'status_flag_mapping': 'preserved; processing and visibility states not fully mapped',
            'requires_review': True, 'scope': 'manufacturer Other Discomfort summary; not medical clearance'}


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


import threading
_DEVICE_SESSION_LOCK=threading.Lock()

def load_device_sessions(adb, serial, transport=None):
    from device_actions import RemoteUiLease
    with _DEVICE_SESSION_LOCK:
        with (RemoteUiLease(adb,serial) if transport is None else transport.lease()):
            return _load_device_sessions_locked(adb, serial, transport=transport)

def _load_device_sessions_locked(adb, serial, transport=None):
    spec = importlib.util.spec_from_file_location('profile_cache', Path(__file__).with_name('probe-profile-cache.py'))
    cache = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(cache)
    base = [adb, '-s', serial]
    def call(*args):
        if transport is None:return subprocess.check_output(base + list(args), text=True, timeout=10).strip()
        if not args or args[0]!='shell':raise ApiReadError('Unsupported session read transport')
        result=transport.shell(list(args[1:]),timeout=10,limit=262144)
        if result.returncode:raise ApiReadError('Device session read failed')
        return result.stdout.decode().strip()
    if not call('shell', 'id').startswith('uid=2000(shell)'):
        raise ApiReadError('Existing non-root ADB shell required')
    pid = call('shell', 'pidof', 'com.speediance.faraday')
    if not pid.isdigit():
        raise ApiReadError('Exactly one running Speediance process required')
    port = call('forward', 'tcp:0', 'jdwp:' + pid) if transport is None else None
    try:
        with (socket.create_connection(('127.0.0.1', int(port)), timeout=3) if transport is None else transport.open('jdwp:'+pid,timeout=3)) as stream:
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
                    native_map=client.field(preferences,'mMap')
                    profiles=json.loads(client.string_value(client.selected_value(native_map,'flutter.users'),262144))
                    active=json.loads(client.string_value(client.selected_value(native_map,'flutter.HealthUserInfo'),262144)).get('appUserId')
                    break
                if profiles is not None and active is not None:break
            if not isinstance(profiles, list) or not 1 <= len(profiles) <= 16:
                raise ApiReadError('Unsupported cached session list')
            sessions = [AccountSession(item.get('serverType'), item.get('appUserId'), item.get('token')) for item in profiles]
            keys = {(s.server_type, s.app_user_id) for s in sessions}
            if len(keys) != len(sessions) or sum(s.app_user_id == active for s in sessions) != 1:
                raise ApiReadError('Ambiguous cached account binding')
            return sessions, active
    finally:
        if port is not None:call('forward', '--remove', 'tcp:' + port)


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
    parser.add_argument('--date', help='Explicit date for the muscle summary, YYYY-MM-DD')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--probe-injuries', action='store_true',
                      help='Probe the two mobile injury read paths; export schemas only, no clinical values')
    mode.add_argument('--injuries-only', action='store_true',
                      help='Read injury restrictions and complaint summary, without muscle-load requests')
    parser.add_argument('--output-dir', type=Path, help='Optional private per-profile context files, never credentials')
    args = parser.parse_args()
    if args.probe_injuries or args.injuries_only:
        if args.date:
            parser.error('Injury reads have no date parameter; omit --date')
    else:
        if not args.date:
            parser.error('--date is required for the muscle summary')
        validate_read('/mobile/userHealth/recovery/detailByDate', {'dateStr': args.date})
    config = WebConfig.download()  # Validate the public protocol before loading credentials.
    sessions, active = load_device_sessions(args.adb, args.serial)
    reports = []
    for slot, session in enumerate(sessions):
        if not args.all_profiles and session.app_user_id != active:
            continue
        client = ProfileApi(config, session)
        try:
            if args.probe_injuries:
                report = client.probe_injuries()
                if args.output_dir:
                    key = hashlib.sha256(f'{session.server_type}:{session.app_user_id}'.encode()).hexdigest()[:16]
                    write_private(args.output_dir / ('injury-probe-' + key + '.json'), report)
                reports.append({'slot': slot, **report})
                continue
            if args.injuries_only:
                client.verify_account()
                mapping_error = None
                try:
                    index = catalog_muscles(client.catalog())
                except ApiReadError as error:
                    index, mapping_error = {}, unavailable(error)
                injuries = client.read_injuries(index)
                if mapping_error:
                    injuries['muscle_mapping'] = mapping_error
                if args.output_dir:
                    key = hashlib.sha256(f'{session.server_type}:{session.app_user_id}'.encode()).hexdigest()[:16]
                    write_private(args.output_dir / ('injuries-' + key + '.json'),
                                  {'server_type': session.server_type, 'app_user_id': session.app_user_id,
                                   'account_verified': True, 'injury_restrictions': injuries,
                                   'planning_ready': False})
                reports.append({'slot': slot, 'account_verified': True, 'requests': client.requests,
                                'injury_restrictions_status': injuries['status'],
                                'body_exclusions_status': injuries['body_exclusions']['status'],
                                'other_discomfort_status': injuries['other_discomfort']['status'],
                                'planning_ready': False})
                continue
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
