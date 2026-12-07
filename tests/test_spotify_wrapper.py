import sys,tempfile,time,uuid,unittest,copy,json
from pathlib import Path
from unittest.mock import patch
import xml.etree.ElementTree as ET
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import spotify_wrapper as sw
import test_family_planner as fixtures
from family_planner import FamilyStore,FamilyError,encoded

def tree(current='Owner',saved=('Child A','Child B')):
 root=ET.Element('hierarchy');drawer=ET.SubElement(root,'node',{'package':'com.spotify.music'});header=ET.SubElement(drawer,'node',{'package':'com.spotify.music'})
 for name in (current,'Profil ansehen'):ET.SubElement(header,'node',{'package':'com.spotify.music','text':name})
 for name in (*saved,'Konto hinzufügen'):ET.SubElement(drawer,'node',{'package':'com.spotify.music','text':name,'bounds':'[0,0][80,60]'})
 return root
class SpotifyWrapperTests(unittest.TestCase):
 def setUp(self):
  fixtures.FamilyTests.setUp(self);self.store.pair_parent_device(self.cap,self.root/'pair',self.root/'code');sw.tables(self.store)
  with self.store.db:self.store.db.execute('INSERT INTO settings VALUES(?,?)',('spotify_bindings',encoded({self.ids[101]:'Owner'})))
 def tearDown(self):fixtures.FamilyTests.tearDown(self)
 def envelope(self,**changes):
  req={'request_id':str(uuid.uuid4()),'profile_id':self.ids[101],'action':'prepare','created_at_epoch':int(time.time())};req.update(changes);now=int(time.time());return self.store._device_envelope({'purpose':'spotify_account_prepare','device_id':self.store._parent_device()['device_id'],'request':req,'issued_at_epoch':now,'expires_at_epoch':now+120})
 def test_exact_native_menu_and_no_background_playlist_name_match(self):
  root=tree();self.assertEqual(sw.current_account(root),'Owner');self.assertEqual(sw.account_target(root,'Child B').get('text'),'Child B');ET.SubElement(root,'node',{'package':'com.spotify.music','text':'Other account'})
  with self.assertRaises(FamilyError):sw.account_target(root,'Other account')
 def test_duplicate_account_label_is_ambiguous(self):
  with self.assertRaises(FamilyError):sw.account_target(tree(saved=('Child A','Child A')),'Child A')
 def test_signing_replay_and_unknown_action(self):
  env=self.envelope();sw.accept(self.store,[env],self.cap);sw.accept(self.store,[env],self.cap);self.assertEqual(self.store.db.execute('SELECT COUNT(*) FROM spotify_requests').fetchone()[0],1)
  with self.assertRaises(FamilyError):sw.accept(self.store,[self.envelope(action='training_start')],self.cap)
  bad=copy.deepcopy(env);bad['mac']='bad'
  with self.assertRaises(FamilyError):sw.accept(self.store,[bad],self.cap)
 def test_expired_request_never_executes(self):
  env=self.envelope(created_at_epoch=int(time.time())-130);sw.accept(self.store,[env],self.cap);self.assertEqual(self.store.db.execute('SELECT status FROM spotify_requests').fetchone()[0],'blocked')
 def test_profile_changed_blocks_before_native_ui(self):
  env=self.envelope();sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[102]}),patch.object(sw,'NativeUi') as cls:
   result=sw.run(self.path,'fake','fake',self.cap,rid);cls.return_value.prepare.assert_not_called();cls.return_value.restore.assert_not_called()
  self.assertFalse(result['spotify_account_verified'])
 def test_account_readback_and_return_to_native_no_media_on_prepare(self):
  env=self.envelope();sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(sw,'NativeUi') as cls:
   cls.return_value.prepare.return_value='Owner';result=sw.run(self.path,'fake','fake',self.cap,rid);cls.return_value.prepare.assert_called_once_with('Owner');cls.return_value.restore.assert_called_once();cls.return_value.run.assert_not_called()
  self.assertTrue(result['spotify_account_verified']);self.assertFalse(result['training_started'])

 def test_no_fallback_to_owner_for_unlinked_family_account(self):
  env=self.envelope(profile_id=self.ids[102]);sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[102]}),patch.object(sw,'NativeUi') as cls:
   result=sw.run(self.path,'fake','fake',self.cap,rid);cls.return_value.prepare.assert_not_called();cls.return_value.restore.assert_not_called()
  self.assertEqual(result['error'],'spotify_account_not_linked')
 def test_completed_operation_is_not_replayed(self):
  env=self.envelope();sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(sw,'NativeUi') as cls:
   cls.return_value.prepare.return_value='Owner';sw.run(self.path,'fake','fake',self.cap,rid);result=sw.run(self.path,'fake','fake',self.cap,rid);self.assertEqual(cls.return_value.prepare.call_count,1)
  self.assertTrue(result['reused'])

 def test_artist_name_with_pin_substring_does_not_block_profile_menu(self):
  home=ET.Element('hierarchy');ET.SubElement(home,'node',{'package':'com.spotify.music','text':'The Pineapple Thief'})
  ET.SubElement(home,'node',{'package':'com.spotify.music','content-desc':'Zum Profil und zu den Einstellungen'})
  ui=sw.NativeUi('fake','fake')
  with patch.object(ui,'tree',side_effect=[home,tree()]),patch.object(ui,'tap') as tap:
   self.assertEqual(sw.current_account(ui.menu()),'Owner');tap.assert_called_once()
 def test_actual_pin_screen_does_not_tap(self):
  root=ET.Element('hierarchy');ET.SubElement(root,'node',{'package':'com.spotify.music','text':'PIN eingeben'})
  ui=sw.NativeUi('fake','fake')
  with patch.object(ui,'tree',return_value=root),patch.object(ui,'tap') as tap:
   with self.assertRaises(FamilyError):ui.menu()
   tap.assert_not_called()

 def test_play_targets_device_spotify_receiver_after_account_verification(self):
  env=self.envelope(action='play');sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(sw,'NativeUi') as cls:
   cls.return_value.prepare.return_value='Owner';result=sw.run(self.path,'fake','fake',self.cap,rid);cls.return_value.media.assert_called_once_with('play',rid);cls.return_value.restore.assert_called_once()
  self.assertTrue(result['spotify_account_verified']);self.assertEqual(sw.state(self.store)['requests'][0]['action'],'play')

 def test_failed_check_return_does_not_send_an_empty_shell_argument(self):
  ui=sw.NativeUi('fake','fake')
  with patch.object(ui,'run') as run:
   ui.restore();args=run.call_args.args;self.assertNotIn('',args);self.assertNotIn('spotify_verified_label',args)

 def test_return_reuses_running_speediance_activity(self):
  ui=sw.NativeUi('fake','fake')
  with patch.object(ui,'run') as run:
   ui.restore();navigation=run.call_args_list[0].args
   self.assertIn('--activity-reorder-to-front',navigation)
   self.assertIn('com.speediance.faraday/.MainActivity',navigation)
   self.assertNotIn('-S',navigation)

 def test_primary_check_error_survives_a_second_return_error(self):
  env=self.envelope();sw.accept(self.store,[env],self.cap);rid=json.loads(env['payload'])['request']['request_id']
  with patch('active_profile.device',return_value={'profile_id':self.ids[101]}),patch.object(sw,'NativeUi') as cls:
   cls.return_value.prepare.side_effect=FamilyError('spotify_ui_interrupted');cls.return_value.restore.side_effect=RuntimeError('return failed');result=sw.run(self.path,'fake','fake',self.cap,rid)
  self.assertEqual(result['error'],'spotify_ui_interrupted');self.assertTrue(result['return_to_speediance_failed']);self.assertEqual(self.store.db.execute('SELECT error FROM spotify_requests WHERE request_id=?',(rid,)).fetchone()[0],'spotify_ui_interrupted')

 def test_shell_transport_preserves_full_account_names_and_literal_punctuation(self):
  import shlex
  ui=sw.NativeUi('fake','fake');args=['am','start','--es','spotify_verified_label',"Child A's Name"]
  with patch.object(sw.subprocess,'check_output',return_value=b'ok') as call:
   ui.run('shell',*args);self.assertEqual(call.call_args.args[0],['fake','-s','fake','shell',shlex.join(args)])


class SpotifyPlaybackStateTests(unittest.TestCase):
 def test_reads_only_unique_spotify_session(self):
  raw='package=com.android.bluetooth\nstate=PlaybackState {state=7}\npackage=com.spotify.music\nstate=PlaybackState {state=3}\n'
  self.assertEqual(sw.playback_state(raw),3);self.assertIsNone(sw.playback_state(raw+raw));self.assertIsNone(sw.playback_state('package=another.app\nstate=PlaybackState {state=3}'))
 def test_voice_account_check_returns_to_native_app_without_opening_player_dialog(self):
  ui=sw.NativeUi('fake','fake');ui.return_controls=False
  with patch.object(ui,'run') as run:
   ui.restore();args=run.call_args.args;self.assertIn('finish_spotify_account_check',args);self.assertNotIn('open_music_controls',args)
