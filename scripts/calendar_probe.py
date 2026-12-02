#!/usr/bin/env python3
"""Read-only calendar probe for one explicitly bound family account; tokens stay in RAM."""
import argparse
import json
from pathlib import Path
from family_planner import FamilyStore
from speediance_api import ProfileApi,WebConfig,ApiReadError,load_device_sessions,validate_read,write_private


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--db',type=Path,default=Path('diagnostics/family/family.sqlite'))
    target=parser.add_mutually_exclusive_group(required=True);target.add_argument('--profile');target.add_argument('--owner',action='store_true')
    parser.add_argument('--serial',required=True);parser.add_argument('--date',required=True)
    parser.add_argument('--adb',default=str(Path.home()/'Library/Android/sdk/platform-tools/adb'))
    parser.add_argument('--use-device-sessions',action='store_true',required=True);parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args()
    validate_read('/app/v4/trainingCalendar/dayDataWithTrainingGoal',{'dateStr':args.date,'deviceType':1})
    store=FamilyStore(args.db)
    try:profile=store.profile(store._setting('owner_profile_id') if args.owner else args.profile)
    finally:store.close()
    sessions,_=load_device_sessions(args.adb,args.serial)
    matches=[s for s in sessions if (s.server_type,s.app_user_id)==(profile['server_type'],profile['app_user_id'])]
    if len(matches)!=1:raise ApiReadError('Selected bound account session unavailable or ambiguous')
    reader=ProfileApi(WebConfig.download(),matches[0]);result=reader.calendar(args.date)
    write_private(args.output,result)
    print(json.dumps({'account_verified':True,'requests':reader.requests,'calendar_read':True,
                      'calendar_written':False,'reservation_verified':False}))


if __name__=='__main__':
    try:main()
    except ApiReadError:raise SystemExit('Calendar read failed; no write performed and no credentials logged.') from None
