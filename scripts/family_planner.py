#!/usr/bin/env python3
"""Private local family profiles, constrained exercise choices and owner-approved plan versions.

No cloud generation, manufacturer writes, network listener or training execution.
Approval/review capability stays on the owner's computer and is never part of a plan.
"""
import argparse
import base64
import time
from datetime import datetime, timezone, timedelta
import hashlib
import hmac
import json
import math
import os
from pathlib import Path
import secrets
import sqlite3
import uuid
import re
import unicodedata

MAX_SNAPSHOT_AGE = timedelta(hours=24)
KINDS = {'push', 'pull', 'legs', 'upper_body', 'core', 'full_body', 'custom'}
KIND_MUSCLES = {'push': {2, 3, 4, 7}, 'pull': {1, 5, 6, 12, 14, 17},
                'legs': {8, 9, 10, 13, 15}}


def core_or_unclear(exercise):
    """Conservative draft exclusion, not a medical promise of zero stabilisation."""
    muscles=set((exercise.get('main_muscle_ids') or [])+(exercise.get('auxiliary_muscle_ids') or []))
    title=unicodedata.normalize('NFKC',exercise.get('title','')).casefold()
    return (not exercise.get('metadata_complete') or bool(muscles&{11,16,17})
            or exercise.get('training_part_id') in {17,18}
            or bool(re.search(r'\b(?:bauch\w*|abdominal\w*|abs|core|rumpf\w*|crunch\w*|plank\w*|sit[ -]?ups?|dead[ -]?bug|tote[rn]?\s+käfer|russian\s+twist|pallof|holzfäller\w*|wood[ -]?chop|beinheben|knieheben|knee\s+raise|unterarmstütz|seitstütz|hüftheben|beckenheben|brücke\w*|hip[ -]?thrust|glute[ -]?bridge|hollow\w*|mountain\s+climber|bird[ -]?dog)\b',title)))


class FamilyError(ValueError):
    pass


def encoded(value):
    return json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(',', ':'), allow_nan=False)


def digest(value):
    return hashlib.sha256(encoded(value).encode()).hexdigest()


def now_iso():
    return datetime.now(timezone.utc).isoformat()


def parse_time(value):
    try:
        result = datetime.fromisoformat(value)
        if result.tzinfo is None:
            raise ValueError()
        return result.astimezone(timezone.utc)
    except (ValueError, TypeError):
        raise FamilyError('A source timestamp with timezone is required') from None


def positive(value):
    if type(value) is not int or value <= 0:
        raise FamilyError('A positive integer identity is required')
    return value


def id_list(value):
    if not isinstance(value, list):
        raise FamilyError('An explicit identity list is required')
    return sorted({positive(x) for x in value})


def private_file(path, data):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_CREAT | os.O_WRONLY | os.O_TRUNC, 0o600)
    os.fchmod(fd, 0o600)
    with os.fdopen(fd, 'w') as stream:
        stream.write(data)


def normalized_snapshot(context, profile):
    if (context.get('account_verified') is not True or context.get('server_type') != profile['server_type']
            or type(context.get('app_user_id')) is not int or context['app_user_id'] != profile['app_user_id']):
        raise FamilyError('Source account does not match the target family profile')
    fetched = context.get('fetched_at')
    parse_time(fetched)
    blacklist = context.get('blacklist', {})
    injuries = context.get('injury_restrictions', {})
    body, history = injuries.get('body_exclusions', {}), injuries.get('other_discomfort', {})
    def source_ids(source, key, field, complete):
        if source.get('status') != 'available' or source.get(complete) is not True:
            return None
        values = source.get(key)
        if not isinstance(values, list):
            return None
        try:
            return id_list([row[field] for row in values])
        except (FamilyError, KeyError, TypeError):
            return None
    blocked = source_ids(blacklist, 'movements', 'movement_id', 'complete_for_returned_catalog')
    excluded = source_ids(body, 'excluded_muscles', 'muscle_config_id', 'complete_for_returned_selection_catalog')
    complaint = None
    if history.get('status') == 'available' and isinstance(history.get('text'), str):
        complaint = {'text': history['text'], 'source_updated_at': history.get('source_updated_at'),
                     'show': history.get('raw_show_injury'), 'update_success': history.get('raw_update_success')}
    catalog = context.get('exercise_catalog')
    if not isinstance(catalog, list) or not catalog:
        raise FamilyError('A complete projected exercise catalog is required')
    clean, seen = [], set()
    for item in catalog:
        key = positive(item.get('movement_id'))
        if key in seen:
            raise FamilyError('Duplicate catalog movement')
        seen.add(key)
        main, auxiliary, complete = None, None, False
        if item.get('metadata_complete') is True:
            try:
                main, auxiliary = id_list(item['main_muscle_ids']), id_list(item['auxiliary_muscle_ids'])
                complete = bool(main)
            except (FamilyError, KeyError):
                pass
        clean.append({'movement_id': key, 'title': str(item.get('title') or ''),
                      'main_muscle_ids': main, 'auxiliary_muscle_ids': auxiliary, 'metadata_complete': complete,
                      'training_part_id':item.get('training_part_id') if type(item.get('training_part_id')) is int else None,
                      'accessories':id_list(item.get('accessories',[])), 'accessories_known':item.get('accessories_known') is True})
    freshness = context.get('muscle_freshness', {})
    from training_context import normalized_history,normalized_muscles
    # The current API has no verified individual measurement time; never rank it as fresh.
    return {'fetched_at': fetched, 'blacklisted_movement_ids': blocked, 'excluded_muscle_ids': excluded,
            'complaint': complaint, 'catalog': clean, 'muscle_freshness_status': 'unknown',
            'muscle_catalog_names':{k:v for k,v in context.get('muscle_catalog_names',{}).items() if isinstance(k,str) and k.isdecimal() and int(k)>0 and isinstance(v,str) and 0<len(v)<=120},
            'excluded_muscle_names': {str(x['muscle_config_id']): str(x.get('name') or '') for x in (body.get('excluded_muscles', []) if excluded is not None else [])},
            'muscle_freshness_source_updated_at': freshness.get('source_updated_at'),
            'muscle_display':normalized_muscles(freshness),
            'training_history':normalized_history(context.get('training_history'))}


def clean_plan(payload, role):
    if not isinstance(payload, dict) or set(payload) - {'name', 'kind', 'duration_minutes', 'exercises','avoid_core'}:
        raise FamilyError('Unsupported plan fields; approval metadata is never accepted from a draft')
    kind, duration = payload.get('kind'), payload.get('duration_minutes')
    if kind not in KINDS or type(duration) is not int or not 1 <= duration <= 180:
        raise FamilyError('Specify training kind and duration from 1 to 180 minutes')
    exercises = payload.get('exercises')
    if not isinstance(exercises, list) or not 1 <= len(exercises) <= 100:
        raise FamilyError('A draft needs explicit catalog exercises')
    clean = []
    for item in exercises:
        if not isinstance(item, dict) or set(item) - {'movement_id', 'sets', 'repetitions', 'duration_seconds', 'rest_seconds', 'weight_kg', 'phase'}:
            raise FamilyError('Unsupported exercise fields')
        row = {'movement_id': positive(item.get('movement_id'))}
        if 'phase' in item:
            if item['phase'] not in ('warm_up','main','cool_down'):raise FamilyError('Invalid plan phase')
            row['phase']=item['phase']
        for key, limit in [('sets', 100), ('repetitions', 1000), ('duration_seconds', 3600), ('rest_seconds', 3600)]:
            if key in item:
                if type(item[key]) is not int or not (0 if key == 'rest_seconds' else 1) <= item[key] <= limit:
                    raise FamilyError('Invalid draft exercise quantity')
                row[key] = item[key]
        if 'weight_kg' in item:
            weight = item['weight_kg']
            if type(weight) not in (int, float) or not math.isfinite(weight) or not 0 <= weight <= 10000:
                raise FamilyError('Invalid explicit weight')
            row['weight_kg'] = weight
        clean.append(row)
    name = payload.get('name') or (f'Abenteuer-Runde · {duration} Min' if role == 'child'
                                   else f'{kind.replace("_", " ").title()} · {duration} Minuten')
    if not isinstance(name, str) or not 1 <= len(name.strip()) <= 120:
        raise FamilyError('Invalid plan name')
    if 'avoid_core' in payload and type(payload['avoid_core']) is not bool:raise FamilyError('Explicit core exclusion required')
    return {'name': name.strip(), 'kind': kind, 'duration_minutes': duration, 'exercises': clean,
            **({'avoid_core':payload['avoid_core']} if 'avoid_core' in payload else {})}


REQUEST_KINDS={'push','pull','legs','upper_body','core','full_body'}


def clean_workout_options(value):
    fields={'duration_minutes','warm_up','cool_down','kind','low_setup','rest_seconds','notes'}
    if not isinstance(value,dict) or not fields<=set(value) or set(value)-fields-{'avoid_core','muscle_ids'}:
        raise FamilyError('Unsupported workout request options')
    if type(value['duration_minutes']) is not int or value['duration_minutes'] not in range(15,181,15):
        raise FamilyError('Duration must use 15-minute steps from 15 to 180')
    if any(type(value[k]) is not bool for k in ('warm_up','cool_down','low_setup')):
        raise FamilyError('Explicit warm-up, cool-down and setup choices required')
    if 'avoid_core' in value and type(value['avoid_core']) is not bool:raise FamilyError('Explicit core exclusion required')
    if not isinstance(value['kind'],str) or value['kind'] not in REQUEST_KINDS:
        raise FamilyError('Training kind is unavailable; verified history is not connected yet')
    if type(value['rest_seconds']) is not int or value['rest_seconds'] not in (0,15,30,45,60,90,120):
        raise FamilyError('Unsupported rest duration')
    if not isinstance(value['notes'],str) or len(value['notes'])>2000:
        raise FamilyError('Notes must contain at most 2000 characters')
    if 'muscle_ids' in value:
        ids=value['muscle_ids']
        if not isinstance(ids,list) or len(ids)>64 or any(type(i) is not int or i<=0 for i in ids) or len(set(ids))!=len(ids):raise FamilyError('Invalid selected muscles')
    return {**value,'notes':value['notes'].strip()}


class FamilyStore:
    def __init__(self, path):
        self.path = Path(path)
        self.path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        fd = os.open(self.path, os.O_CREAT | os.O_RDWR, 0o600)
        os.fchmod(fd, 0o600)
        os.close(fd)
        self.db = sqlite3.connect(self.path, timeout=5)
        self.db.row_factory = sqlite3.Row
        self.db.execute('PRAGMA foreign_keys=ON')
        self.db.executescript('''
          CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY, value TEXT NOT NULL);
          CREATE TABLE IF NOT EXISTS profiles(
            profile_id TEXT PRIMARY KEY, server_type INTEGER NOT NULL, app_user_id INTEGER NOT NULL,
            display_name TEXT NOT NULL, role TEXT NOT NULL CHECK(role IN ('adult','child')),
            age INTEGER, preferences TEXT NOT NULL,
            UNIQUE(server_type, app_user_id));
          CREATE TABLE IF NOT EXISTS snapshots(
            profile_id TEXT PRIMARY KEY REFERENCES profiles(profile_id), data TEXT NOT NULL);
          CREATE TABLE IF NOT EXISTS reviews(
            profile_id TEXT NOT NULL REFERENCES profiles(profile_id), complaint_hash TEXT NOT NULL,
            reviewed_at TEXT NOT NULL, decision TEXT NOT NULL, PRIMARY KEY(profile_id, complaint_hash));
          CREATE TABLE IF NOT EXISTS workout_requests(
            request_id TEXT PRIMARY KEY, profile_id TEXT NOT NULL REFERENCES profiles(profile_id),
            request_hash TEXT NOT NULL, payload TEXT NOT NULL, status TEXT NOT NULL, received_at TEXT NOT NULL);
          CREATE TABLE IF NOT EXISTS plans(
            plan_id TEXT NOT NULL, version INTEGER NOT NULL, profile_id TEXT NOT NULL REFERENCES profiles(profile_id),
            content TEXT NOT NULL, content_hash TEXT NOT NULL, status TEXT NOT NULL,
            created_at TEXT NOT NULL, approved_at TEXT, approval_constraints_hash TEXT,
            PRIMARY KEY(plan_id, version));
        ''')

    def close(self):
        self.db.close()

    def _setting(self, key):
        row = self.db.execute('SELECT value FROM settings WHERE key=?', (key,)).fetchone()
        return row[0] if row else None

    def child_approval_required(self):
        policy=json.loads(self._setting('family_policy') or '{}')
        return policy.get('child_approval_required',True)

    def import_family_policy(self,envelope,capability):
        self._owner(capability);device=self._parent_device()
        if not isinstance(envelope,dict) or set(envelope)!={'payload','mac'} or not isinstance(envelope['payload'],str):raise FamilyError('Invalid family policy envelope')
        raw=envelope['payload'];expected=hmac.new(base64.b64decode(device['secret']),raw.encode(),hashlib.sha256).hexdigest()
        if not isinstance(envelope['mac'],str) or not hmac.compare_digest(expected,envelope['mac']):raise FamilyError('Invalid family policy signature')
        policy=json.loads(raw)
        if (not isinstance(policy,dict) or set(policy)!={'schema_version','purpose','device_id','revision','child_approval_required'}
            or type(policy['schema_version']) is not int or policy['schema_version']!=1 or policy['purpose']!='family_policy'
            or policy['device_id']!=device['device_id'] or type(policy['revision']) is not int or not 1<=policy['revision']<=2147483647
            or type(policy['child_approval_required']) is not bool):raise FamilyError('Invalid family policy')
        old=json.loads(self._setting('family_policy') or '{}')
        if policy['revision']<old.get('revision',0):raise FamilyError('Stale family policy')
        if policy['revision']==old.get('revision',0):
            if policy!=old:raise FamilyError('Conflicting family policy revision')
            return False
        with self.db:self.db.execute('INSERT INTO settings VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value',('family_policy',encoded(policy)))
        return True

    def bootstrap(self, manifest, key_path):
        entries = manifest.get('profiles') if isinstance(manifest, dict) else None
        if not isinstance(entries, list) or not entries or len(entries) > 16:
            raise FamilyError('Explicit family account bindings required')
        profiles, owners, bindings = [], [], set()
        for item in entries:
            server, uid = positive(item.get('server_type')), positive(item.get('app_user_id'))
            key = (server, uid)
            if key in bindings:
                raise FamilyError('Duplicate family account binding')
            bindings.add(key)
            label, role, age = item.get('display_name'), item.get('role'), item.get('age')
            if not isinstance(label, str) or not label.strip() or role not in ('adult', 'child'):
                raise FamilyError('Explicit profile name and role required')
            if age is not None and (type(age) is not int or not 0 < age < 130):
                raise FamilyError('Invalid age')
            if role == 'child' and (age is None or age >= 18):
                raise FamilyError('Child role requires a declared age under 18; role never changes automatically')
            if role == 'adult' and age is not None and age < 18:
                raise FamilyError('A minor cannot be registered as an adult')
            pid = str(uuid.uuid5(uuid.NAMESPACE_URL, f'monster-companion:{server}:{uid}'))
            profiles.append((pid, server, uid, label.strip(), role, age))
            if item.get('owner') is True:
                if role != 'adult':
                    raise FamilyError('The approval owner must be an adult')
                owners.append(pid)
        if len(owners) != 1:
            raise FamilyError('Exactly one adult approval owner is required')
        old_owner = self._setting('owner_profile_id')
        if old_owner and old_owner != owners[0]:
            raise FamilyError('Changing the approval owner requires a separate migration')
        # Validate the whole manifest before performing any mutation.
        for row in profiles:
            previous = self.db.execute('SELECT role,age FROM profiles WHERE profile_id=?', (row[0],)).fetchone()
            if previous and (previous['role'], previous['age']) != (row[4], row[5]):
                raise FamilyError('Role/age changes require explicit migration, never automatic promotion')
        if not old_owner:
            if Path(key_path).exists():
                raise FamilyError('Refusing to overwrite an existing owner capability')
            capability = secrets.token_hex(32)
            private_file(key_path, capability + '\n')
        with self.db:
            for row in profiles:
                self.db.execute('INSERT INTO profiles VALUES(?,?,?,?,?,?,?) ON CONFLICT(profile_id) DO UPDATE SET display_name=excluded.display_name',
                                row + (encoded({}),))
            if not old_owner:
                self.db.executemany('INSERT INTO settings VALUES(?,?)',
                                    [('owner_profile_id', owners[0]), ('owner_key_hash', digest(capability))])
        return self.profiles()

    def _owner(self, capability):
        expected = self._setting('owner_key_hash')
        if not isinstance(capability, str) or not expected or not hmac.compare_digest(digest(capability.strip()), expected):
            raise FamilyError('Explicit owner capability required')

    def profiles(self):
        return [dict(row) for row in self.db.execute('SELECT profile_id,server_type,app_user_id,display_name,role,age FROM profiles ORDER BY display_name')]

    def profile(self, pid):
        row = self.db.execute('SELECT * FROM profiles WHERE profile_id=?', (pid,)).fetchone()
        if not row:
            raise FamilyError('Unknown family profile')
        return dict(row)

    def sync(self, pid, context):
        profile = self.profile(pid)
        snapshot = normalized_snapshot(context, profile)
        with self.db:
            self.db.execute('INSERT INTO snapshots VALUES(?,?) ON CONFLICT(profile_id) DO UPDATE SET data=excluded.data',
                            (pid, encoded(snapshot)))
        return self.context(pid)

    def set_preferences(self, pid, preferences, capability):
        self._owner(capability)
        self.profile(pid)
        if not isinstance(preferences, dict) or set(preferences) - {'kind', 'duration_minutes', 'excluded_muscle_ids', 'excluded_movement_ids'}:
            raise FamilyError('Unsupported preference fields')
        value = dict(preferences)
        if 'kind' in value and value['kind'] not in KINDS:
            raise FamilyError('Unsupported preferred training kind')
        if 'duration_minutes' in value and (type(value['duration_minutes']) is not int or not 1 <= value['duration_minutes'] <= 180):
            raise FamilyError('Invalid preferred duration')
        for key in ('excluded_muscle_ids', 'excluded_movement_ids'):
            if key in value:
                value[key] = id_list(value[key])
        # Partial preference updates preserve other local wishes and exclusions.
        merged = {**json.loads(self.profile(pid)['preferences']), **value}
        with self.db:
            self.db.execute('UPDATE profiles SET preferences=? WHERE profile_id=?', (encoded(merged), pid))

    def context(self, pid):
        profile = self.profile(pid)
        row = self.db.execute('SELECT data FROM snapshots WHERE profile_id=?', (pid,)).fetchone()
        data = json.loads(row[0]) if row else None
        prefs = json.loads(profile['preferences'])
        reasons = []
        if data is None:
            reasons.append('sync_required')
            data = {'blacklisted_movement_ids': None, 'excluded_muscle_ids': None, 'complaint': None, 'catalog': []}
        else:
            age = datetime.now(timezone.utc) - parse_time(data['fetched_at'])
            if age > MAX_SNAPSHOT_AGE or age < -timedelta(minutes=5):
                reasons.append('sync_required')
        if data['blacklisted_movement_ids'] is None or data['excluded_muscle_ids'] is None or data['complaint'] is None:
            reasons.append('restriction_source_unavailable')
        complaint = data['complaint']
        complaint_hash = digest(complaint)
        reviewed = self.db.execute('SELECT decision FROM reviews WHERE profile_id=? AND complaint_hash=?', (pid, complaint_hash)).fetchone()
        decision = json.loads(reviewed[0]) if reviewed else None
        if complaint is not None:
            # Only the observed complete/visible state is understood so far.
            if type(complaint['show']) is not int or complaint['show'] != 1 or complaint['update_success'] is not True:
                reasons.append('complaint_processing_state_unknown')
            if complaint['text'].strip() and decision is None:
                reasons.append('complaint_review_required')
        blocked = sorted(set(data['blacklisted_movement_ids'] or []) | set(prefs.get('excluded_movement_ids', [])))
        excluded = sorted(set(data['excluded_muscle_ids'] or []) | set(prefs.get('excluded_muscle_ids', [])))
        # The injury endpoint returns the current response time even for empty
        # histories. Preserve it in the source snapshot, but do not mistake it
        # for a changed restriction when there is no complaint text.
        effective_complaint=complaint
        if complaint is not None and not complaint['text'].strip():
            effective_complaint={k:v for k,v in complaint.items() if k!='source_updated_at'}
        constraint_data={'blocked':blocked,'excluded':excluded,'complaint':effective_complaint,'review':decision}
        if 11 in excluded:constraint_data['abdominal_core_policy']=1
        constraints_hash=digest(constraint_data)
        return {'profile_id': pid, 'display_name': profile['display_name'], 'role': profile['role'],
                'preferences': prefs, 'snapshot': data, 'blocked_movement_ids': blocked,
                'excluded_muscle_ids': excluded, 'complaint_hash': complaint_hash,
                'complaint_review': decision,
                'constraints_hash': constraints_hash, 'blocking_reasons': sorted(set(reasons)),
                'parent_approval_required': profile['role'] == 'child' and self.child_approval_required(),
                'muscle_freshness_status': 'unknown'}

    def review_complaint(self, pid, expected_hash, capability, *, decision, note, muscle_ids=(), movement_ids=()):
        self._owner(capability)
        if decision not in ('structured_exclusions', 'manual_plans_only') or not isinstance(note, str) or not note.strip():
            raise FamilyError('A documented owner decision is required')
        muscles, movements = id_list(list(muscle_ids)), id_list(list(movement_ids))
        if decision == 'structured_exclusions' and not muscles and not movements:
            raise FamilyError('Translate the complaint into explicit exclusions, or require manual plan review')
        with self.db:
            self.db.execute('BEGIN IMMEDIATE')
            ctx = self.context(pid)
            if not hmac.compare_digest(ctx['complaint_hash'], expected_hash):
                raise FamilyError('Complaint changed; review the current profile context')
            if ctx['snapshot']['complaint'] is None:
                raise FamilyError('An unavailable complaint source cannot be acknowledged')
            prefs = dict(ctx['preferences'])
            prefs['excluded_muscle_ids'] = sorted(set(prefs.get('excluded_muscle_ids', [])) | set(muscles))
            prefs['excluded_movement_ids'] = sorted(set(prefs.get('excluded_movement_ids', [])) | set(movements))
            self.db.execute('UPDATE profiles SET preferences=? WHERE profile_id=?', (encoded(prefs), pid))
            self.db.execute('INSERT INTO reviews VALUES(?,?,?,?) ON CONFLICT(profile_id,complaint_hash) DO UPDATE SET reviewed_at=excluded.reviewed_at,decision=excluded.decision',
                            (pid, expected_hash, now_iso(), encoded({'mode': decision, 'note': note.strip()})))
        return self.context(pid)

    def _issues(self, ctx, content):
        issues = [{'code': reason} for reason in ctx['blocking_reasons']]
        catalog = {x['movement_id']: x for x in ctx['snapshot']['catalog']}
        for entry in content['exercises']:
            key = entry['movement_id']
            exercise = catalog.get(key)
            if (content.get('avoid_core') is True or 11 in ctx['excluded_muscle_ids']) and (not exercise or core_or_unclear(exercise)):
                issues.append({'code':'core_excluded','movement_id':key})
            if key in ctx['blocked_movement_ids']:
                issues.append({'code': 'movement_excluded', 'movement_id': key})
            if not exercise or exercise['metadata_complete'] is not True:
                issues.append({'code': 'muscle_metadata_unknown', 'movement_id': key})
            else:
                overlap = sorted((set(exercise['main_muscle_ids']) | set(exercise['auxiliary_muscle_ids'])) & set(ctx['excluded_muscle_ids']))
                if overlap:
                    issues.append({'code': 'muscle_excluded', 'movement_id': key, 'muscle_ids': overlap})
                # Gym catalog config 16 / region 18 means "whole body". It is
                # not evidence that an excluded muscle is uninvolved (the live
                # catalog labels Dead Bug this way). Deny ambiguous coverage
                # whenever the profile excludes a muscle, including old plans.
                if ctx['excluded_muscle_ids'] and (16 in set(exercise['main_muscle_ids']+exercise['auxiliary_muscle_ids']) or exercise.get('training_part_id')==18):
                    issues.append({'code':'restriction_coverage_unknown','movement_id':key})
        return issues

    def exercise_options(self, pid, *, prepare_child_draft=False, capability=None, kind=None, limit=20):
        ctx = self.context(pid)
        if ctx['role'] == 'child':
            if not prepare_child_draft:
                return []
            self._owner(capability)
        if ctx['blocking_reasons'] or (ctx['complaint_review'] or {}).get('mode') == 'manual_plans_only':
            return []
        kind = kind or ctx['preferences'].get('kind', 'full_body')
        if kind not in KINDS:
            raise FamilyError('Unknown training kind')
        result = []
        for item in ctx['snapshot']['catalog']:
            content = {'exercises': [{'movement_id': item['movement_id']}]}
            if self._issues(ctx, content):
                continue
            if kind=='upper_body' and item.get('training_part_id') not in {11,12,13,16}:continue
            if kind=='core' and item.get('training_part_id')!=17:continue
            if kind in KIND_MUSCLES and not set(item['main_muscle_ids']) & KIND_MUSCLES[kind]:
                continue
            result.append({**item, 'use': 'draft_candidate', 'muscle_freshness_status': 'unknown'})
        return sorted(result, key=lambda x: (x['title'], x['movement_id']))[:max(0, min(limit, 200))]

    def draft(self, pid, payload, plan_id=None):
        profile = self.profile(pid)
        content = clean_plan(payload, profile['role'])
        if plan_id:
            owner = self.db.execute('SELECT profile_id FROM plans WHERE plan_id=? LIMIT 1', (plan_id,)).fetchone()
            if not owner or owner[0] != pid:
                raise FamilyError('A plan revision must stay with its original profile')
        else:
            plan_id = str(uuid.uuid4())
        with self.db:
            version = self.db.execute('SELECT COALESCE(MAX(version),0)+1 FROM plans WHERE plan_id=?', (plan_id,)).fetchone()[0]
            self.db.execute('INSERT INTO plans VALUES(?,?,?,?,?,?,?,?,?)',
                            (plan_id, version, pid, encoded(content), digest(content),
                             'pending_parent' if profile['role'] == 'child' else 'draft', now_iso(), None, None))
        return self.plan(pid, plan_id, version)

    def plan(self, pid, plan_id, version):
        self.profile(pid)
        row = self.db.execute('SELECT * FROM plans WHERE profile_id=? AND plan_id=? AND version=?', (pid, plan_id, version)).fetchone()
        if not row:
            raise FamilyError('Plan version not found for this profile')
        result = dict(row)
        result['content'] = json.loads(result['content'])
        ctx = self.context(pid)
        result['constraints_hash'] = ctx['constraints_hash']
        result['conflicts'] = self._issues(ctx, result['content'])
        if (result['status'] == 'approved' and (ctx['complaint_review'] or {}).get('mode') == 'manual_plans_only'
                and result['approval_constraints_hash'] != ctx['constraints_hash']):
            result['conflicts'].append({'code': 'plan_review_for_current_complaint_required'})
        optional=ctx['role']=='child' and not ctx['parent_approval_required'] and result['status']=='pending_parent'
        if optional and (ctx['complaint_review'] or {}).get('mode')=='manual_plans_only':
            result['conflicts'].append({'code':'plan_review_for_current_complaint_required'})
        result['selectable'] = (result['status'] == 'approved' or optional) and not result['conflicts']
        return result

    def approve(self, pid, plan_id, version, expected_plan_hash, expected_constraints_hash, capability):
        self._owner(capability)
        with self.db:
            self.db.execute('BEGIN IMMEDIATE')
            value = self.plan(pid, plan_id, version)
            if not (hmac.compare_digest(value['content_hash'], expected_plan_hash)
                    and hmac.compare_digest(value['constraints_hash'], expected_constraints_hash)):
                raise FamilyError('Plan or constraints changed; inspect this exact version again')
            if value['conflicts']:
                raise FamilyError('Current profile restrictions prevent approval')
            if value['status'] == 'approved':
                return value
            self.db.execute('UPDATE plans SET status=?,approved_at=?,approval_constraints_hash=? WHERE plan_id=? AND version=? AND profile_id=?',
                            ('approved', now_iso(), value['constraints_hash'], plan_id, version, pid))
        return self.plan(pid, plan_id, version)

    def library(self, pid):
        self.profile(pid)
        rows = self.db.execute('SELECT plan_id,version FROM plans WHERE profile_id=? ORDER BY created_at,version', (pid,)).fetchall()
        return [self.plan(pid, row[0], row[1]) for row in rows]

    def suggestions(self, pid, **options):
        ctx = self.context(pid)
        # Drafts never become training choices; approved content is revalidated on every read.
        latest = {}
        for plan in self.library(pid):
            if plan['selectable']:
                latest[(plan['plan_id'],plan['status']=='approved')] = plan
        approved = [p for p in latest.values() if p['selectable'] and p['status']=='approved']
        optional = [p for p in latest.values() if p['selectable'] and p['status']=='pending_parent']
        approved_versions={p['plan_id']:p['version'] for p in approved}
        optional=[p for p in optional if p['version']>approved_versions.get(p['plan_id'],0)]
        pref = ctx['preferences']
        approved.sort(key=lambda p: (p['content']['kind'] != pref.get('kind', p['content']['kind']),
                                     abs(p['content']['duration_minutes'] - pref.get('duration_minutes', p['content']['duration_minutes']))))
        return {'profile_id': pid, 'display_name': ctx['display_name'], 'parent_approval_required': ctx['parent_approval_required'],
                'blocking_reasons': ctx['blocking_reasons'], 'approved_plans': approved, 'optional_plans':optional,
                'exercise_options': self.exercise_options(pid, **options),
                'new_plans_status': 'pending_parent' if ctx['role'] == 'child' else 'draft',
                'muscle_freshness_status': 'unknown'}

    def device_view(self):
        """Display mirror: no complaints or approval capability; optional child drafts stay explicitly unapproved."""
        profiles, deadlines = [], []
        for profile in self.profiles():
            pid = profile['profile_id']
            ctx, choices = self.context(pid), self.suggestions(pid)
            fetched = ctx['snapshot'].get('fetched_at')
            if fetched:
                deadlines.append(int((parse_time(fetched) + MAX_SNAPSHOT_AGE).timestamp()))
            else:
                deadlines.append(0)
            catalog = {x['movement_id']: x for x in ctx['snapshot']['catalog']}
            plans,optional_plans = [],[]
            for value in choices['approved_plans']+choices['optional_plans']:
                content = json.loads(encoded(value['content']))
                for exercise in content['exercises']:
                    exercise['title'] = catalog.get(exercise['movement_id'], {}).get('title', '')
                from speediance_import import device_preview
                approved=value['status']=='approved'
                (plans if approved else optional_plans).append({'plan_id': value['plan_id'], 'version': value['version'],
                              'approved': approved, 'approval_optional':not approved, 'constraints_hash':ctx['constraints_hash'], 'content': content,
                              'import_preview': device_preview(self, pid, value['plan_id'], value['version'],interactive=profile['role']=='adult')})
            ideas = [{'movement_id': x['movement_id'], 'title': x['title']}
                     for x in choices['exercise_options']]
            from training_context import display_context
            profiles.append({'profile_id': pid, 'display_name': profile['display_name'], 'role': profile['role'],
                             'parent_approval_required': choices['parent_approval_required'],
                             'training_history_status':ctx['snapshot'].get('training_history',{}).get('status','unavailable'),
                             'context_ready': not choices['blocking_reasons'], 'constraints_hash':ctx['constraints_hash'],
                             'approved_plans': plans, 'optional_plans':optional_plans, 'exercise_ideas': ideas,
                             'training_context':display_context(self,pid) if profile['role']=='adult' else None})
        owner = self.profile(self._setting('owner_profile_id'))
        return {'schema_version': 1, 'exported_at_epoch': int(datetime.now(timezone.utc).timestamp()),
                'expires_at_epoch': min(deadlines) if deadlines else 0,
                'owner_display_name': owner['display_name'], 'owner_profile_id':owner['profile_id'], 'profiles': profiles,
                'family_policy':json.loads(self._setting('family_policy') or '{}')}

    def import_workout_requests(self, requests, capability):
        """Capture local adult wishes only. Never creates/approves a plan or calls a model."""
        self._owner(capability)
        if not isinstance(requests,list) or len(requests)>500:
            raise FamilyError('Invalid workout request batch')
        imported=0
        for request in requests:
            if not isinstance(request,dict) or set(request)-{'authorization'}!={'schema_version','request_id','profile_id','created_at_epoch','options'}:
                raise FamilyError('Invalid workout request fields')
            if type(request['schema_version']) is not int or request['schema_version']!=1:
                raise FamilyError('Unsupported workout request schema')
            try:
                if str(uuid.UUID(request['request_id']))!=request['request_id']:raise ValueError()
            except (ValueError,TypeError,AttributeError):raise FamilyError('Invalid request identity') from None
            if type(request['created_at_epoch']) is not int or not 946684800<=request['created_at_epoch']<=time.time()+300:
                raise FamilyError('Invalid request timestamp')
            if not isinstance(request['profile_id'],str):raise FamilyError('Invalid request profile')
            profile=self.profile(request['profile_id'])
            if profile['role']!='adult':raise FamilyError('This request flow is reserved for adult profiles')
            clean={**request,'options':clean_workout_options(request['options'])}
            key=digest(clean)
            with self.db:
                existing=self.db.execute('SELECT request_hash FROM workout_requests WHERE request_id=?',(request['request_id'],)).fetchone()
                if existing:
                    if existing[0]!=key:raise FamilyError('Request identity reused with different content')
                    continue
                if 'authorization' in clean:
                    from chatgpt_planner import verify_generation_authorization
                    verify_generation_authorization(self,clean)
                status='awaiting_context' if self.context(profile['profile_id'])['blocking_reasons'] else 'awaiting_planning'
                self.db.execute('INSERT INTO workout_requests VALUES(?,?,?,?,?,?)',
                                (request['request_id'],profile['profile_id'],key,encoded(clean),status,now_iso()))
                imported+=1
        return {'imported':imported,'received':len(requests),'model_calls':0,'plans_created':0}

    def workout_requests(self, pid):
        self.profile(pid)
        return [{'request_id':r['request_id'],'status':r['status'],'received_at':r['received_at'],
                 'request':json.loads(r['payload'])} for r in self.db.execute('SELECT * FROM workout_requests WHERE profile_id=? ORDER BY received_at',(pid,))]

    def pair_parent_device(self, capability, setup_path, code_path):
        """Owner-authorized first pairing; setup file is consumed into Android private storage."""
        self._owner(capability)
        if self._setting('parent_device'):
            raise FamilyError('A parent device is already paired; no silent replacement')
        if Path(setup_path).exists() or Path(code_path).exists():
            raise FamilyError('Refusing to overwrite enrollment files')
        device={'device_id':str(uuid.uuid4()),'secret':base64.b64encode(secrets.token_bytes(32)).decode()}
        code=''.join(secrets.choice('0123456789') for _ in range(12))
        setup={**device,'schema_version':1,'enrollment_hash':hashlib.sha256(code.encode()).hexdigest()}
        private_file(setup_path,encoded(setup));private_file(code_path,code+'\n')
        with self.db:
            self.db.execute('INSERT INTO settings VALUES(?,?)',('parent_device',encoded(device)))
        return {'paired':True,'setup_file_created':True,'code_file_created':True}

    def _parent_device(self):
        data=self._setting('parent_device')
        if not data:raise FamilyError('Pair the parent device first')
        return json.loads(data)

    def _device_envelope(self, payload):
        secret=base64.b64decode(self._parent_device()['secret'],validate=True)
        raw=encoded(payload)
        return {'payload':raw,'mac':hmac.new(secret,raw.encode(),hashlib.sha256).hexdigest()}

    def parent_review(self, capability):
        self._owner(capability)
        device=self._parent_device();public=self.device_view();profiles=[]
        for profile in self.profiles():
            if profile['role']!='child':continue
            ctx=self.context(profile['profile_id']);catalog={x['movement_id']:x for x in ctx['snapshot']['catalog']}
            pending=[]
            for plan in self.library(profile['profile_id']):
                if plan['status']!='pending_parent':continue
                pending.append({'plan_id':plan['plan_id'],'version':plan['version'],'content':plan['content'],
                                'content_hash':plan['content_hash'],'constraints_hash':plan['constraints_hash'],
                                'conflicts':plan['conflicts'],
                                'titles':{str(x['movement_id']):catalog.get(x['movement_id'],{}).get('title','Unbekannte Übung') for x in plan['content']['exercises']}})
            names=ctx['snapshot'].get('excluded_muscle_names',{})
            profiles.append({'profile_id':profile['profile_id'],'display_name':profile['display_name'],'role':'child',
                             'constraints_hash':ctx['constraints_hash'],'context_ready':not ctx['blocking_reasons'],
                             'blocking_reasons':ctx['blocking_reasons'],
                             'excluded_muscles':[names.get(str(x)) or 'Zusätzlicher Muskelausschluss' for x in ctx['excluded_muscle_ids']],
                             'blocked_movements':[catalog.get(x,{}).get('title','Ausgeschlossene Übung') for x in ctx['blocked_movement_ids']],
                             'complaint_text':(ctx['snapshot'].get('complaint') or {}).get('text',''),
                             'plans':pending})
        payload={'schema_version':1,'device_id':device['device_id'],'bundle_id':str(uuid.uuid4()),
                 'exported_at_epoch':public['exported_at_epoch'],'expires_at_epoch':public['expires_at_epoch'],'profiles':profiles}
        self.db.execute('CREATE TABLE IF NOT EXISTS parent_exports(bundle_id TEXT PRIMARY KEY,payload TEXT NOT NULL)')
        with self.db:self.db.execute('INSERT INTO parent_exports VALUES(?,?)',(payload['bundle_id'],encoded(payload)))
        return self._device_envelope(payload)

    def import_parent_receipts(self, envelopes, capability):
        self._owner(capability);device=self._parent_device()
        if not isinstance(envelopes,list) or len(envelopes)>1000:raise FamilyError('Invalid receipt batch')
        self.db.execute('CREATE TABLE IF NOT EXISTS parent_receipts(event_id TEXT PRIMARY KEY,receipt TEXT NOT NULL)')
        imported=0
        for envelope in envelopes:
            if not isinstance(envelope,dict) or set(envelope)!={'payload','mac'} or not isinstance(envelope['payload'],str):
                raise FamilyError('Invalid receipt envelope')
            expected=hmac.new(base64.b64decode(device['secret']),envelope['payload'].encode(),hashlib.sha256).hexdigest()
            if not isinstance(envelope['mac'],str) or not hmac.compare_digest(expected,envelope['mac']):
                raise FamilyError('Receipt authentication failed')
            data=json.loads(envelope['payload'])
            required={'schema_version','device_id','bundle_id','event_id','profile_id','plan_id','version','content_hash','constraints_hash','approved_at_epoch'}
            if not isinstance(data,dict) or set(data)!=required or data['schema_version']!=1 or data['device_id']!=device['device_id']:
                raise FamilyError('Receipt device or schema mismatch')
            if not isinstance(data['event_id'],str) or not data['event_id'] or type(data['version']) is not int:
                raise FamilyError('Invalid receipt identity')
            saved=self.db.execute('SELECT receipt FROM parent_receipts WHERE event_id=?',(data['event_id'],)).fetchone()
            if saved:
                if saved[0]!=encoded(envelope):raise FamilyError('Receipt identity reused')
                continue
            try:row=self.db.execute('SELECT payload FROM parent_exports WHERE bundle_id=?',(data['bundle_id'],)).fetchone()
            except sqlite3.OperationalError:row=None
            if not row:raise FamilyError('Unknown review bundle')
            bundle=json.loads(row[0]);stamp=data['approved_at_epoch']
            if (type(stamp) is not int or not bundle['exported_at_epoch']<=stamp<bundle['expires_at_epoch'] or stamp>time.time()+300):
                raise FamilyError('Approval outside the review validity window')
            candidates=[p for profile in bundle['profiles'] if profile['profile_id']==data['profile_id'] for p in profile['plans']
                        if p['plan_id']==data['plan_id'] and p['version']==data['version']]
            if (len(candidates)!=1 or candidates[0]['conflicts'] or candidates[0]['content_hash']!=data['content_hash']
                    or candidates[0]['constraints_hash']!=data['constraints_hash'] or self.profile(data['profile_id'])['role']!='child'):
                raise FamilyError('Receipt does not match an approvable child draft')
            # Rechecks the current snapshot and exact immutable content, including stale data.
            self.approve(data['profile_id'],data['plan_id'],data['version'],data['content_hash'],data['constraints_hash'],capability)
            with self.db:self.db.execute('INSERT INTO parent_receipts VALUES(?,?)',(data['event_id'],encoded(envelope)))
            imported+=1
        return {'imported':imported,'received':len(envelopes)}


def sync_device(store, adb, serial, day, *, profile_id=None):
    import speediance_api as api
    selected=[store.profile(profile_id)] if profile_id is not None else store.profiles()
    profiles = {(p['server_type'], p['app_user_id']): p for p in selected}
    cfg = api.WebConfig.download()
    sessions, active = api.load_device_sessions(adb, serial)
    reports = []
    for session in sessions:
        profile = profiles.get((session.server_type, session.app_user_id))
        if not profile:
            continue
        client = api.ProfileApi(cfg, session)
        context = client.context(day, include_catalog=True)
        result = store.sync(profile['profile_id'], context)
        reports.append({'profile_id': profile['profile_id'], 'display_name': profile['display_name'],
                        'parent_approval_required': result['parent_approval_required'],
                        'blocking_reasons': result['blocking_reasons'], 'catalog_movements': len(result['snapshot']['catalog'])})
    if len(reports) != len(profiles):
        raise FamilyError('Not all bound family accounts are available; missing profiles were not rebound')
    return reports


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--db', type=Path, default=Path('diagnostics/family/family.sqlite'))
    sub = parser.add_subparsers(dest='command', required=True)
    boot = sub.add_parser('bootstrap');boot.add_argument('bindings', type=Path);boot.add_argument('--new-owner-key', type=Path, required=True)
    sub.add_parser('profiles')
    wishes=sub.add_parser('import-workout-requests');wishes.add_argument('input',type=Path);wishes.add_argument('--owner-key',type=Path,required=True)
    wishes_list=sub.add_parser('workout-requests');wishes_list.add_argument('profile_id')
    pair=sub.add_parser('pair-parent-device');pair.add_argument('--owner-key',type=Path,required=True);pair.add_argument('--setup-output',type=Path,required=True);pair.add_argument('--code-output',type=Path,required=True)
    review_export=sub.add_parser('export-parent-review');review_export.add_argument('output',type=Path);review_export.add_argument('--owner-key',type=Path,required=True)
    receipts=sub.add_parser('import-parent-receipts');receipts.add_argument('input',type=Path);receipts.add_argument('--owner-key',type=Path,required=True)
    export = sub.add_parser('export-device');export.add_argument('output', type=Path)
    sync = sub.add_parser('sync');sync.add_argument('--serial', required=True);sync.add_argument('--date', required=True)
    sync.add_argument('--adb', default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    sync.add_argument('--use-device-sessions', action='store_true', required=True)
    for name in ('context','suggest','library'):
        command = sub.add_parser(name);command.add_argument('profile_id')
        if name == 'suggest':
            command.add_argument('--prepare-child-draft', action='store_true');command.add_argument('--owner-key', type=Path)
            command.add_argument('--kind', choices=sorted(KINDS))
    draft = sub.add_parser('draft');draft.add_argument('profile_id');draft.add_argument('payload', type=Path);draft.add_argument('--plan-id')
    plan = sub.add_parser('plan');plan.add_argument('profile_id');plan.add_argument('plan_id');plan.add_argument('version', type=int)
    approve = sub.add_parser('approve');approve.add_argument('profile_id');approve.add_argument('plan_id');approve.add_argument('version', type=int)
    approve.add_argument('--plan-sha256', required=True);approve.add_argument('--constraints-sha256', required=True);approve.add_argument('--owner-key', type=Path, required=True)
    review = sub.add_parser('review-complaint');review.add_argument('profile_id');review.add_argument('--complaint-sha256', required=True);review.add_argument('--owner-key', type=Path, required=True)
    review.add_argument('--decision', choices=['structured_exclusions','manual_plans_only'], required=True)
    review.add_argument('--note', required=True);review.add_argument('--exclude-muscle', type=int, nargs='*', default=[]);review.add_argument('--exclude-movement', type=int, nargs='*', default=[])
    prefs = sub.add_parser('preferences');prefs.add_argument('profile_id');prefs.add_argument('payload', type=Path);prefs.add_argument('--owner-key', type=Path, required=True)
    args = parser.parse_args()
    store = FamilyStore(args.db)
    def key():
        path = getattr(args, 'owner_key', None)
        return path.read_text().strip() if path else None
    try:
        if args.command == 'bootstrap':result = store.bootstrap(json.loads(args.bindings.read_text()), args.new_owner_key)
        elif args.command == 'profiles':result = store.profiles()
        elif args.command == 'import-workout-requests':result=store.import_workout_requests(json.loads(args.input.read_text()),key())
        elif args.command == 'workout-requests':result=store.workout_requests(args.profile_id)
        elif args.command == 'pair-parent-device':result=store.pair_parent_device(key(),args.setup_output,args.code_output)
        elif args.command == 'export-parent-review':
            private_file(args.output,encoded(store.parent_review(key())));result={'exported':True}
        elif args.command == 'import-parent-receipts':result=store.import_parent_receipts(json.loads(args.input.read_text()),key())
        elif args.command == 'export-device':
            result = store.device_view();private_file(args.output, encoded(result))
            result = {'profiles': len(result['profiles']), 'exported': True,
                      'complaints_exported': False, 'unapproved_plans_exported': False}
        elif args.command == 'sync':result = sync_device(store, args.adb, args.serial, args.date)
        elif args.command == 'context':result = store.context(args.profile_id)
        elif args.command == 'library':result = store.library(args.profile_id)
        elif args.command == 'suggest':result = store.suggestions(args.profile_id, prepare_child_draft=args.prepare_child_draft, capability=key(), kind=args.kind)
        elif args.command == 'draft':result = store.draft(args.profile_id, json.loads(args.payload.read_text()), args.plan_id)
        elif args.command == 'plan':result = store.plan(args.profile_id, args.plan_id, args.version)
        elif args.command == 'approve':result = store.approve(args.profile_id, args.plan_id, args.version, args.plan_sha256, args.constraints_sha256, key())
        elif args.command == 'review-complaint':result = store.review_complaint(args.profile_id, args.complaint_sha256, key(), decision=args.decision, note=args.note, muscle_ids=args.exclude_muscle, movement_ids=args.exclude_movement)
        else:
            store.set_preferences(args.profile_id, json.loads(args.payload.read_text()), key());result = store.context(args.profile_id)
        print(json.dumps(result, ensure_ascii=False, indent=2))
    finally:
        store.close()


if __name__ == '__main__':
    try:
        main()
    except (FamilyError, OSError, json.JSONDecodeError) as error:
        raise SystemExit('Family operation failed: ' + str(error))
