#!/usr/bin/env python3
"""Invoke our root-free template UI adapter. Snapshots are private local diagnostics."""
import argparse
import json
from pathlib import Path
import shlex
import subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('action', choices=['inspect', 'open_templates', 'create_template', 'name_template',
                                'add_exercise', 'save_template', 'open_test_template',
                                'select_exercise', 'search_exercise', 'submit_search', 'confirm_exercise', 'read_test_template'])
p.add_argument('--serial', required=True)
p.add_argument('--adb', default=str(Path.home() / 'Library/Android/sdk/platform-tools/adb'))
p.add_argument('--template-name')
p.add_argument('--exercise')
p.add_argument('--snapshot-file', type=Path)
a = p.parse_args()
command = ['am', 'instrument', '-w', '-e', 'action', a.action]
if a.template_name:command+=['-e','template_name',a.template_name]
if a.exercise:command+=['-e','exercise',a.exercise]
command.append('de.monstercompanion.templateadapter/.TemplateAdapter')
s = subprocess.check_output([a.adb, '-s', a.serial, 'shell', shlex.join(command)], text=True, timeout=30)
line = next((line for line in s.splitlines() if line.startswith('INSTRUMENTATION_RESULT: snapshot=')), None)
if line is None:
    error = next((line for line in s.splitlines() if line.startswith('INSTRUMENTATION_RESULT: error=')), 'No structured adapter result')
    raise SystemExit(error)
d = json.loads(line.split('snapshot=', 1)[1])
if a.snapshot_file:
    a.snapshot_file.parent.mkdir(parents=True, exist_ok=True)
    a.snapshot_file.write_text(json.dumps(d, ensure_ascii=False, indent=2))
summary = {'uid': d['uid'], 'nodes': len(d['nodes']), 'action_performed': d['action_performed']}
if d.get('template'):
    summary['template'] = d['template']
print(json.dumps(summary, ensure_ascii=False))
