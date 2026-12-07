"""Resolve the native account cache to exactly one local family profile; no tokens exported."""
import time
from family_planner import FamilyError

def bind(store,sessions,active):
    matches=[s for s in sessions if s.app_user_id==active]
    if len(matches)!=1:raise FamilyError('active_profile_ambiguous')
    native=matches[0]
    profiles=[p for p in store.profiles() if (p['server_type'],p['app_user_id'])==(native.server_type,native.app_user_id)]
    if len(profiles)!=1:raise FamilyError('active_profile_unmapped')
    p=profiles[0];now=int(time.time())
    return {'status':'bound','profile_id':p['profile_id'],'display_name':p['display_name'],'role':p['role'],'observed_at_epoch':now,'expires_at_epoch':now+18,'source':'native_speediance_account_cache'}

def device(store,adb,serial,transport=None):
    from speediance_api import load_device_sessions
    sessions,active=load_device_sessions(adb,serial) if transport is None else load_device_sessions(adb,serial,transport=transport)
    return bind(store,sessions,active)
