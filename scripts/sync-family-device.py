#!/usr/bin/env python3
"""Refresh read-only manufacturer context, authenticate parent receipts and publish family views.

No plan creation, PIN choice, training action or manufacturer write. Requires the owner's local key.
"""
import argparse
from datetime import datetime
import json
from pathlib import Path
import subprocess
import tempfile
from zoneinfo import ZoneInfo
from family_planner import FamilyStore, FamilyError, encoded, private_file, sync_device

REMOTE='/sdcard/Android/data/de.monstercompanion.app/files/'


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--import-workout-requests',action='store_true',help='Explicitly capture device wishes without creating plans or calling a model')
    p.add_argument('--serial',required=True);p.add_argument('--owner-key',type=Path,required=True)
    p.add_argument('--db',type=Path,default=Path('diagnostics/family/family.sqlite'))
    p.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    p.add_argument('--date',default=datetime.now(ZoneInfo('Europe/Berlin')).date().isoformat())
    p.add_argument('--use-device-sessions',action='store_true',required=True)
    args=p.parse_args();store=FamilyStore(args.db);key=args.owner_key.read_text().strip()
    adb=[args.adb,'-s',args.serial]
    try:
        store._owner(key);store._parent_device()
        reports=sync_device(store,args.adb,args.serial,args.date)
        policy=subprocess.run(adb+['shell','cat',REMOTE+'family-policy.json'],capture_output=True,timeout=20)
        if policy.returncode==0:
            if len(policy.stdout)>16000:raise FamilyError('Family policy exceeds limit')
            store.import_family_policy(json.loads(policy.stdout),key)
        elif b'No such file or directory' not in policy.stderr:raise FamilyError('Could not read family policy')
        remote=subprocess.run(adb+['shell','cat',REMOTE+'parent-approvals.json'],capture_output=True,timeout=20)
        imported={'imported':0,'received':0}
        if remote.returncode==0:
            if len(remote.stdout)>4000000:raise FamilyError('Receipt batch exceeds limit')
            imported=store.import_parent_receipts(json.loads(remote.stdout),key)
        elif b'No such file or directory' not in remote.stderr:
            raise FamilyError('Could not read the device approval outbox')
        wishes={'imported':0}
        if args.import_workout_requests:
            incoming=subprocess.run(adb+['shell','cat',REMOTE+'workout-requests.json'],capture_output=True,timeout=20)
            if incoming.returncode==0:
                if len(incoming.stdout)>4000000:raise FamilyError('Workout request batch exceeds limit')
                wishes=store.import_workout_requests(json.loads(incoming.stdout),key)
            elif b'No such file or directory' not in incoming.stderr:raise FamilyError('Could not read workout requests')
        views={'family-profiles.json':store.device_view(),'parent-review.json':store.parent_review(key)}
        subprocess.run(adb+['shell','mkdir','-p',REMOTE],check=True,capture_output=True,timeout=20)
        with tempfile.TemporaryDirectory(prefix='companion-family-') as folder:
            for name,value in views.items():
                file=Path(folder)/name;private_file(file,encoded(value))
                subprocess.run(adb+['push',str(file),REMOTE+name+'.incoming'],check=True,capture_output=True,timeout=30)
                subprocess.run(adb+['shell','mv',REMOTE+name+'.incoming',REMOTE+name],check=True,capture_output=True,timeout=20)
        print(json.dumps({'profiles_refreshed':len(reports),'approvals_imported':imported['imported'],
                          'views_published':True,'workout_requests_imported':wishes['imported'],'next_step':'Open family training on the device to refresh its private review.'}))
    finally:store.close()


if __name__=='__main__':
    try:main()
    except (FamilyError,OSError,ValueError,subprocess.SubprocessError):
        raise SystemExit('Family sync did not finish. Check connection, current profile sources and authenticated receipts; no approval was fabricated.')
