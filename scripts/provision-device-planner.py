#!/usr/bin/env python3
"""Export a one-time, paired migration of planner data. No model or vendor calls."""
import argparse
from pathlib import Path
import tempfile
import subprocess

from device_control import envelope
from device_planning import seed_data
from family_planner import FamilyStore, encoded, private_file


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--db',type=Path,default=Path('diagnostics/family/family.sqlite'))
    parser.add_argument('--owner-key',type=Path,default=Path('diagnostics/family/owner.key'))
    parser.add_argument('--serial',required=True)
    parser.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    args=parser.parse_args()
    if not args.db.is_file():
        parser.error('Existing planner database required')
    store=FamilyStore(args.db)
    try:
        private_key=args.owner_key.read_text().strip()
        with store.db:
            store.db.execute('BEGIN IMMEDIATE')
            data=seed_data(store,private_key)
            signed=envelope(store._parent_device(),'local_planning_seed',data,1800)
        value=encoded(signed)
        if len(value.encode())>4_000_000:
            raise SystemExit('Existing planning data exceeds the migration size limit.')
        remote='/sdcard/Android/data/de.monstercompanion.app/files/local-planning-seed.json'
        with tempfile.TemporaryDirectory(prefix='monster-planning-seed-') as tmp:
            file=Path(tmp)/'seed.json'
            private_file(file,value)
            command=[args.adb,'-s',args.serial]
            subprocess.run(command+['push',str(file),remote+'.incoming'],check=True,capture_output=True,timeout=30)
            subprocess.run(command+['shell','mv',remote+'.incoming',remote],check=True,capture_output=True,timeout=10)
        print('Signed migration ready. Open ChatGPT-Konto on the Gym Monster to confirm.')
    finally:
        store.close()


if __name__=='__main__':
    main()
