#!/usr/bin/env python3
"""Start/stop the user's local planning worker without creating a public service."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time
from chatgpt_auth import DEFAULT_ROOT,atomic_private
ROOT=Path(__file__).resolve().parents[1]

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('action',choices=['start','stop','status']);p.add_argument('--serial');args=p.parse_args()
    health=DEFAULT_ROOT/'bridge-health.json'
    current=json.loads(health.read_text()) if health.exists() else {}
    if args.action=='status':print(json.dumps(current));return
    if args.action=='stop':atomic_private(DEFAULT_ROOT/'bridge-stop.json',{'at':time.time()});print('Stop requested; no new model requests will start.');return
    if not args.serial:raise SystemExit('--serial is required for start')
    if current.get('running') and time.time()-current.get('updated_at',0)<20:print('Planning worker is already running.');return
    python=ROOT/'.build-cache/ai-venv/bin/python'
    if not python.is_file():raise SystemExit('Install scripts/requirements-ai.txt in .build-cache/ai-venv first')
    DEFAULT_ROOT.mkdir(mode=0o700,parents=True,exist_ok=True)
    log=os.open(DEFAULT_ROOT/'bridge.log',os.O_CREAT|os.O_APPEND|os.O_WRONLY,0o600);os.fchmod(log,0o600)
    try:
        proc=subprocess.Popen([str(python),str(ROOT/'scripts/chatgpt_bridge.py'),'--serial',args.serial,'--owner-key',str(ROOT/'diagnostics/family/owner.key')],
                              cwd=ROOT,stdin=subprocess.DEVNULL,stdout=log,stderr=log,start_new_session=True)
    finally:os.close(log)
    print(json.dumps({'planning_worker_started':True,'pid':proc.pid,'public_listener':False}))

if __name__=='__main__':main()
