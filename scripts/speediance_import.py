#!/usr/bin/env python3
"""Offline Speediance import preparation. No network, ADB, model calls or device writes.

This is a Companion intent format, NOT a reverse-engineered manufacturer API payload.
The legacy intent bundles remain non-executable. Interactive adult previews use
the separately validated adult_imports/native_import production path.
"""
import argparse
import copy
import json
from pathlib import Path
from family_planner import FamilyError, FamilyStore, digest, encoded, private_file

FORMAT = 'monster_companion_speediance_import_intent'
VERSION = '3.14.01'
CONTRACT_BLOCKERS = (
    'general_editor_write_contract_unverified',
    'saved_template_account_binding_unverified',
    'template_name_limit_unverified',
    'phase_accessory_and_rest_roundtrip_unverified',
)


def seal(value):
    result = copy.deepcopy(value)
    result['bundle_hash'] = digest(result)
    return result


def verify_bundle(value):
    if not isinstance(value, dict):
        raise FamilyError('Invalid import bundle')
    body = {k: v for k, v in value.items() if k != 'bundle_hash'}
    if (value.get('format') != FORMAT or type(value.get('schema_version')) is not int
            or value['schema_version'] != 1 or value.get('bundle_hash') != digest(body)):
        raise FamilyError('Invalid or modified import bundle')
    return body


def prepare(store, profile_id, plan_id, version, capability):
    """Compile an immutable, local review document; do not approve or enqueue anything."""
    store._owner(capability)
    return _prepare(store, profile_id, plan_id, version)


def _prepare(store, profile_id, plan_id, version):
    if type(version) is not int or version < 1:
        raise FamilyError('An exact positive plan version is required')
    plan = store.plan(profile_id, plan_id, version)
    profile = store.profile(profile_id)
    ctx = store.context(profile_id)
    target = {'server_type': profile['server_type'], 'app_user_id': str(profile['app_user_id'])}
    source = {'profile_id': profile_id, 'plan_id': plan_id, 'version': version,
              'content_hash': plan['content_hash'], 'constraints_hash': ctx['constraints_hash'],
              'status': plan['status'], 'approved_at': plan['approved_at'],
              'approval_constraints_hash': plan['approval_constraints_hash']}
    key = digest({'target': target, 'plan_id': plan_id, 'version': version,
                  'content_hash': plan['content_hash']})
    blockers = [{'code': x} for x in CONTRACT_BLOCKERS]
    blockers.extend(copy.deepcopy(plan['conflicts']))
    optional=profile['role']=='child' and not ctx['parent_approval_required'] and plan['selectable']
    if plan['status'] != 'approved' and not optional:
        blockers.append({'code': 'parent_approval_required' if profile['role'] == 'child'
                         else 'plan_review_and_approval_required'})
    # Approval is tied to current restrictions for import, including adult plans.
    if plan['status'] == 'approved' and plan['approval_constraints_hash'] != ctx['constraints_hash']:
        blockers.append({'code': 'approval_constraints_changed'})
    catalog = {x['movement_id']: x for x in ctx['snapshot']['catalog']}
    from history_weights import current
    historical=current(store,profile_id,plan)
    loads={x['position']:x for x in historical['loads']} if historical else {}
    exercises = []
    # Child drafts require current approval or an explicit optional-approval policy with valid constraints.
    if profile['role'] != 'child' or plan['status'] == 'approved' or optional:
        for index, row in enumerate(plan['content']['exercises'], 1):
            item = catalog.get(row['movement_id'], {})
            missing = []
            for field in ('sets', 'rest_seconds', 'phase'):
                if field not in row:
                    missing.append(field)
            if ('repetitions' in row) == ('duration_seconds' in row):
                missing.append('exactly_one_of_repetitions_or_duration_seconds')
            if item.get('accessories_known') is not True:
                missing.append('confirmed_accessories')
            for field in missing:
                blockers.append({'code': 'exercise_field_unresolved', 'exercise': index, 'field': field})
            # Even explicit legacy weight_kg has no verified cable/total or mode meaning.
            load=loads.get(index)
            if load is None:blockers.append({'code': 'load_configuration_unresolved', 'exercise': index})
            elif load['requires_confirmation']:blockers.append({'code':'weight_confirmation_required','exercise':index})
            count = row.get('sets')
            sets = [{'number': n, 'repetitions': row.get('repetitions'),
                     'duration_seconds': row.get('duration_seconds'),
                    'rest_seconds': row.get('rest_seconds'), 'load': copy.deepcopy(load)}
                    for n in range(1, count + 1)] if type(count) is int else []
            exercises.append({'position': index, 'movement_id': str(row['movement_id']),
                              'title': item.get('title'), 'phase': row.get('phase'),
                              'accessories': item.get('accessories') if item.get('accessories_known') is True else None,
                              'sets': sets,
                              'load':copy.deepcopy(load),
                              'unmapped_explicit_weight_kg': row.get('weight_kg')})
    return seal({'format': FORMAT, 'schema_version': 1, 'target_version': VERSION,
                 'import_key': key, 'source': source, 'target_account': target,
                 'proposed_template_name': plan['content']['name'] + ' · MC ' + key[:10],
                 'duration_minutes': plan['content']['duration_minutes'],
                 'avoid_core':plan['content'].get('avoid_core',False),
                 'exercises': exercises, 'blockers': blockers,
                 'execution_supported': False, 'ready_to_write': False,
                 'existing_template_policy': 'never_overwrite; reconcile import_key before retry',
                 'required_live_checks': ['current_target_account', 'current_restrictions',
                                         'inactive_training_and_load', 'no_existing_import_key',
                                         'explicit_owner_transfer_confirmation',
                                         'complete_saved_template_readback']})


def device_preview(store, profile_id, plan_id, version, *, interactive=False):
    """Display projection. Pending child content requires an explicit optional-approval policy; no account IDs."""
    from family_planner import MAX_SNAPSHOT_AGE, parse_time
    profile = store.profile(profile_id)
    plan = store.plan(profile_id, plan_id, version)
    if profile['role'] == 'child' and not plan['selectable']:
        raise FamilyError('Child import preview requires current parent approval')
    bundle = _prepare(store, profile_id, plan_id, version)
    fetched = store.context(profile_id)['snapshot'].get('fetched_at')
    from adult_imports import review,status
    return {'schema_version': 1, 'profile_label': profile['display_name'],
            'import_review':review(store,profile_id,plan_id,version) if interactive and profile['role']=='adult' else None,
            'transfer':status(store,profile_id,plan_id,version) if interactive and profile['role']=='adult' else None,
            'parent_approval_required': profile['role'] == 'child' and store.child_approval_required(),
            'approval_optional': profile['role']=='child' and not store.child_approval_required(),
            'approved': plan['status'] == 'approved',
            'approval_current': plan['status'] == 'approved' and plan['approval_constraints_hash'] == plan['constraints_hash'],
            'expires_at_epoch': int((parse_time(fetched) + MAX_SNAPSHOT_AGE).timestamp()) if fetched else 0,
            'name': plan['content']['name'], 'version': version,
            'duration_minutes': bundle['duration_minutes'],
            'avoid_core':bundle['avoid_core'],
            'exercises': [{k: row[k] for k in ('position', 'title', 'phase', 'accessories', 'sets','load')}
                          for row in bundle['exercises']],
            'blockers': copy.deepcopy(bundle['blockers']),
            'ready_to_write': False}


def validate_current(store, bundle, capability):
    """A checksum alone is not authorization: compare against the actual local plan and context."""
    store._owner(capability)
    body = verify_bundle(bundle)
    try:
        source = body['source']
        current = prepare(store, source['profile_id'], source['plan_id'], source['version'], capability)
    except (KeyError, TypeError):
        raise FamilyError('Invalid import source') from None
    if current != bundle:
        raise FamilyError('Plan, approval, catalog or restrictions changed; prepare again')
    return {'matches_current_local_plan': True, 'ready_to_write': False,
            'device_checked': False, 'blocker_count': len(current['blockers'])}


def compare_readback(bundle, observed):
    """Offline diagnostics for a future normalizer, not evidence that a device was contacted.

A full saved-template observation must contain identities, ordered sets and values.
The legacy test adapter's display-name-only result intentionally cannot pass this contract.
"""
    verify_bundle(bundle)
    if not isinstance(observed, dict):
        raise FamilyError('Invalid normalized readback')
    differences = []
    def compare(path, expected, actual):
        # JSON true/1 must not compare as equivalent field values.
        if type(expected) is not type(actual) or encoded(expected) != encoded(actual):
            differences.append({'field': path, 'code': 'missing_or_different'})
    compare('source', 'speediance_saved_template_detail', observed.get('source'))
    compare('complete', True, observed.get('complete'))
    compare('speediance_version', VERSION, observed.get('speediance_version'))
    compare('target_account', bundle['target_account'], observed.get('target_account'))
    compare('template_name', bundle['proposed_template_name'], observed.get('template_name'))
    rows = observed.get('exercises')
    if not isinstance(rows, list) or len(rows) != len(bundle['exercises']):
        differences.append({'field': 'exercises', 'code': 'count_or_shape_mismatch'})
    else:
        for i, (wanted, actual) in enumerate(zip(bundle['exercises'], rows), 1):
            if not isinstance(actual, dict):
                differences.append({'field': f'exercises.{i}', 'code': 'invalid_shape'})
                continue
            for field in ('position', 'movement_id', 'phase', 'accessories'):
                compare(f'exercises.{i}.{field}', wanted[field], actual.get(field))
            sets = actual.get('sets')
            if not isinstance(sets, list) or len(sets) != len(wanted['sets']):
                differences.append({'field': f'exercises.{i}.sets', 'code': 'count_or_shape_mismatch'})
                continue
            for n, (expected_set, actual_set) in enumerate(zip(wanted['sets'], sets), 1):
                if not isinstance(actual_set, dict):
                    differences.append({'field': f'exercises.{i}.sets.{n}', 'code': 'invalid_shape'})
                    continue
                for field in ('number', 'repetitions', 'duration_seconds', 'rest_seconds'):
                    if field not in actual_set:
                        differences.append({'field': f'exercises.{i}.sets.{n}.{field}', 'code': 'missing'})
                    else:
                        compare(f'exercises.{i}.sets.{n}.{field}', expected_set[field], actual_set[field])
    unresolved = copy.deepcopy(bundle['blockers'])
    # Current bundles never define cable/total, unit and resistance-mode load semantics.
    return {'comparison_only': True, 'device_contacted': False, 'import_verified': False,
            'known_fields_match': not differences, 'differences': differences,
            'unresolved_requirements': unresolved}


def render_preview(bundle):
    """Owner-local review text, containing no credentials or raw health notes."""
    verify_bundle(bundle)
    def cell(value):
        return str(value).replace('|', r'\|').replace('\n', ' ').replace('\r', ' ')
    lines = ['# Speediance-Importvorschau', '',
             'Vorbereitung zur Prüfung. Es wurde nichts an Speediance übertragen.', '',
             '**Vorgeschlagener Name:** ' + cell(bundle['proposed_template_name']),
             '**Planversion:** ' + str(bundle['source']['version']),
             '**Dauer:** ' + str(bundle['duration_minutes']) + ' Minuten',
             '**Freigabestatus:** ' + bundle['source']['status'], '',
             'Gewicht, Einheit, Seitenzuordnung und Widerstandsmodus sind noch nicht bestätigt. '
             'Hersteller-Standardgewichte werden nicht stillschweigend übernommen.', '',
             '| Nr. | Phase | Übung | Kennung | Satzvorgabe | Pause | Zubehör-IDs | Gewichtsreferenz |',
             '| --- | --- | --- | --- | --- | --- | --- | --- |']
    phases = {'warm_up': 'Aufwärmen', 'main': 'Hauptteil', 'cool_down': 'Cool-down'}
    for row in bundle['exercises']:
        sets = row['sets']; first = sets[0] if sets else {}
        dosage = (str(first['repetitions']) + ' Wdh.') if first.get('repetitions') is not None else (str(first['duration_seconds']) + ' s') if first.get('duration_seconds') is not None else 'offen'
        rest = str(first['rest_seconds']) + ' s' if first.get('rest_seconds') is not None else 'offen'
        accessories = ', '.join(map(str, row['accessories'])) if row['accessories'] is not None else 'offen'
        load=row.get('load')
        weight='offen · bestätigen'
        if load and load['status']=='history_reference':
            weight=f"{load['weight_kg']:g} kg · Verlauf {load['source_date']}, Satz {','.join(map(str,load['source_sets']))} · bestätigen"
        elif load and load['status']=='not_required':weight='ohne Gerätegewicht'
        lines.append('| ' + ' | '.join(map(cell, [row['position'], phases.get(row['phase'], 'offen'),
                     row['title'] or 'unbekannt', row['movement_id'], str(len(sets)) + ' × ' + dosage,
                     rest, accessories,weight])) + ' |')
    if not bundle['exercises']:
        lines.extend(['', 'Keine Übungsdaten zur Übertragung bereitgestellt. Kinderentwürfe benötigen zuerst die Elternfreigabe.'])
    lines.extend(['', '## Noch zu klären', ''])
    for issue in bundle['blockers']:
        suffix = ' · Übung ' + str(issue['exercise']) if 'exercise' in issue else ''
        if 'field' in issue: suffix += ' · ' + issue['field']
        lines.append('- ' + issue['code'] + suffix)
    lines.extend(['', 'Der Gerätetest muss Zielkonto, Editorfelder und vollständiges Rücklesen bestätigen. '
                  'Ein Klick auf Speichern allein gilt nicht als Importnachweis.', ''])
    return '\n'.join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--db', type=Path, default=Path('diagnostics/family/family.sqlite'))
    parser.add_argument('--owner-key', type=Path, required=True)
    commands = parser.add_subparsers(dest='action', required=True)
    prep = commands.add_parser('prepare')
    prep.add_argument('--profile', required=True)
    prep.add_argument('--plan', required=True)
    prep.add_argument('--version', type=int, required=True)
    prep.add_argument('--output', type=Path)
    check = commands.add_parser('check')
    check.add_argument('--bundle', type=Path, required=True)
    compare = commands.add_parser('compare')
    compare.add_argument('--bundle', type=Path, required=True)
    compare.add_argument('--readback', type=Path, required=True)
    args = parser.parse_args()
    if not args.db.is_file():
        raise FamilyError('Existing family database required')
    store = FamilyStore(args.db)
    try:
        key = args.owner_key.read_text().strip()
        store._owner(key)
        if args.action == 'prepare':
            result = prepare(store, args.profile, args.plan, args.version, key)
            output = args.output or Path('diagnostics/imports') / (result['import_key'] + '.json')
            private_file(output, encoded(result))
            private_file(output.with_name(output.stem + '-preview.md'), render_preview(result))
            print(json.dumps({'prepared': True, 'ready_to_write': False,
                              'exercises': len(result['exercises']), 'blocker_count': len(result['blockers'])}))
        else:
            bundle = json.loads(args.bundle.read_text())
            current = validate_current(store, bundle, key)
            result = current if args.action == 'check' else compare_readback(bundle, json.loads(args.readback.read_text()))
            print(json.dumps(result))
    finally:
        store.close()


if __name__ == '__main__':
    try:
        main()
    except (FamilyError, OSError, ValueError) as error:
        # Do not log paths, profile identities, raw JSON or health data on failures.
        raise SystemExit('Import preparation failed: ' + (str(error) if isinstance(error, FamilyError) else 'Invalid local input'))
