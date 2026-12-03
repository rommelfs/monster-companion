#!/usr/bin/env python3
"""Install own APK and optionally restore explicitly authorized own accessibility service.

Does not start training, change USB settings, or disable any other accessibility service.
"""
import argparse,subprocess,time
from pathlib import Path
OWN='de.monstercompanion.app/de.monstercompanion.app.TrainingAccessibilityService'
def services(adb):
 raw=subprocess.check_output(adb+['shell','settings','get','secure','enabled_accessibility_services'],timeout=10).decode().strip()
 return [] if raw in ('','null') else raw.split(':')
def ensure(adb):
 current=services(adb)
 report=subprocess.check_output(adb+['shell','dumpsys','accessibility'],timeout=10).decode()
 bound=report.split('Bound services:',1)[-1].split('Enabled services:',1)[0]
 if OWN in current and 'label=Monster Companion' not in bound:
  subprocess.run(adb+['shell','settings','put','secure','enabled_accessibility_services',':'.join(x for x in current if x!=OWN)],check=True,timeout=10);time.sleep(.2);current=services(adb)
 if OWN not in current:subprocess.run(adb+['shell','settings','put','secure','enabled_accessibility_services',':'.join(current+[OWN])],check=True,timeout=10)
 for _ in range(12):
  text=subprocess.check_output(adb+['shell','dumpsys','accessibility'],timeout=10).decode();bound=text.split('Bound services:',1)[-1].split('Enabled services:',1)[0]
  if 'label=Monster Companion' in bound and OWN in services(adb):return
  time.sleep(.5)
 raise RuntimeError('Own accessibility service did not bind; open Android accessibility settings')
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--apk',type=Path);p.add_argument('--enable-companion-accessibility',action='store_true');p.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'));args=p.parse_args()
 if args.apk is None:
  if not args.enable_companion_accessibility:raise SystemExit('Specify APK or explicit own-service repair flag')
  ensure([args.adb,'-s',args.serial]);print('Own accessibility service enabled and bound; no installation or training action.');return
 if not args.apk.is_file():raise SystemExit('APK missing')
 adb=[args.adb,'-s',args.serial];before=services(adb)
 subprocess.run(adb+['shell','input','keyevent','KEYCODE_WAKEUP'],check=True,timeout=10)
 subprocess.run(adb+['install','-r',str(args.apk)],check=True,timeout=120)
 if args.enable_companion_accessibility or OWN in before:ensure(adb);print('Own accessibility service enabled and bound; other services preserved.')
 print('Installed; no training or load action performed.')
if __name__=='__main__':main()
