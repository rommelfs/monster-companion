import sys,time,unittest,json
from pathlib import Path
from types import SimpleNamespace
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from active_profile import bind
from family_planner import FamilyError
class BindingTests(unittest.TestCase):
 def setUp(self):
  self.store=SimpleNamespace(profiles=lambda:[{'profile_id':'TestAdultA','server_type':1,'app_user_id':101,'display_name':'TestAdultA','role':'adult'},{'profile_id':'TestAdultB','server_type':1,'app_user_id':102,'display_name':'TestAdultB','role':'adult'}]);self.sessions=[SimpleNamespace(server_type=1,app_user_id=101,token='never-export-this'),SimpleNamespace(server_type=1,app_user_id=102,token='never-export-this')]
 def test_each_native_account_maps_exactly_and_exports_no_native_session(self):
  for uid,pid in ((101,'TestAdultA'),(102,'TestAdultB')):
   row=bind(self.store,self.sessions,uid);self.assertEqual(row['profile_id'],pid);self.assertGreater(row['expires_at_epoch'],time.time());self.assertNotIn('never-export-this',json.dumps(row));self.assertNotIn('app_user_id',row)
 def test_unknown_native_account_has_no_owner_default(self):
  with self.assertRaises(FamilyError):bind(self.store,self.sessions,999)
 def test_duplicate_native_identity_is_rejected(self):
  with self.assertRaises(FamilyError):bind(self.store,self.sessions+[self.sessions[0]],101)
 def test_unmapped_native_account_is_rejected(self):
  with self.assertRaises(FamilyError):bind(self.store,[SimpleNamespace(server_type=2,app_user_id=101)],101)
