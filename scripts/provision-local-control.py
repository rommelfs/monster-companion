#!/usr/bin/env python3
"""One-time paired native identity mapping for on-device controls. No tokens exported."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
from device_control import envelope
from family_planner import FamilyStore,encoded,private_file

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial',required=True)
    p.add_argument('--db',type=Path,default=Path('diagnostics/family/family.sqlite'))
    p.add_argument('--owner-key',type=Path,default=Path('diagnostics/family/owner.key'))
    p.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    args=p.parse_args()
    store=FamilyStore(args.db)
    try:
        store._owner(args.owner_key.read_text().strip())
        spotify=json.loads(store._setting('spotify_bindings') or '{}')
        profiles=[{**{k:row[k] for k in ('profile_id','server_type','app_user_id','display_name')},'spotify_label':spotify.get(row['profile_id'],'')} for row in store.profiles()]
        value=envelope(store._parent_device(),'local_control_profiles',{'profiles':profiles},600)
        remote='/sdcard/Android/data/de.monstercompanion.app/files/local-control-profiles.json'
        with tempfile.TemporaryDirectory(prefix='monster-local-profiles-') as folder:
            path=Path(folder)/'profiles.json';private_file(path,encoded(value))
            subprocess.run([args.adb,'-s',args.serial,'push',str(path),remote+'.incoming'],check=True,capture_output=True,timeout=10)
            subprocess.run([args.adb,'-s',args.serial,'shell','mv',remote+'.incoming',remote],check=True,capture_output=True,timeout=10)
        print(json.dumps({'local_profile_mapping_published':True,'profiles':len(profiles),'session_tokens_exported':False}))
    finally:store.close()

if __name__=='__main__':main()
