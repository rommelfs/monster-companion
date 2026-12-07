import sys
import unittest
import contextlib
import io
import json
import tempfile
from unittest.mock import patch
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
import weight_ui_adapter as adapter

def fixture(values=tuple(range(14,23)),*,off=False,clipped=False):
    numbers=[]
    if clipped:numbers.append('<node package="com.speediance.faraday" content-desc="13" bounds="[36,1578][36,1752]"/>')
    for i,value in enumerate(values):
        left=36+i*112;numbers.append(f'<node package="com.speediance.faraday" content-desc="{value}" bounds="[{left},1578][{left+112},1752]"/>')
    load='AUSSCHALTEN' if off else 'EINSCHALTEN'
    return ('<hierarchy><node package="com.speediance.faraday" content-desc="FREIES TRAINING"/>'
            '<node package="com.speediance.faraday" content-desc="Beidseitiges Gewicht (kg)"/>'
            f'<node package="com.speediance.faraday" content-desc="{load}" enabled="true" clickable="true"/>'
            '<node package="com.speediance.faraday" class="android.widget.HorizontalScrollView" enabled="true" scrollable="true" bounds="[36,1578][1044,1752]">'+''.join(numbers)+'</node></hierarchy>')

class WeightAdapterTests(unittest.TestCase):
    def test_absolute_target_uses_visible_geometry_and_keeps_drag_inside_wheel(self):
        state=adapter.inspect(fixture());self.assertEqual(state['current_kg'],18)
        command=adapter.plan(state,16,18)
        self.assertEqual((command['x'],command['end_x'],command['y']),(540,764,1665))
    def test_clipped_zero_width_edge_does_not_hide_the_real_current_weight(self):
        self.assertEqual(adapter.inspect(fixture(clipped=True))['current_kg'],18)
    def test_active_load_foreign_app_and_non_kg_are_rejected(self):
        for xml in [fixture(off=True),fixture().replace(adapter.PACKAGE,'foreign.app'),fixture().replace('(kg)','(lb)'),fixture().replace('FREIES TRAINING','Startseite')]:
            with self.assertRaises(adapter.Rejected):adapter.inspect(xml)
    def test_changed_weight_and_invisible_targets_do_not_reuse_an_old_plan(self):
        state=adapter.inspect(fixture())
        with self.assertRaises(adapter.Rejected):adapter.plan(state,16,19)
        with self.assertRaises(adapter.Rejected):adapter.plan(state,30,18)
    def test_duplicate_wheel_or_last_button_is_rejected(self):
        xml=fixture();wheel=xml[xml.index('<node package="com.speediance.faraday" class='):xml.rindex('</hierarchy>')]
        for wrong in [xml.replace('</hierarchy>',wheel+'</hierarchy>'),xml.replace('</hierarchy>','<node package="com.speediance.faraday" content-desc="EINSCHALTEN" enabled="true" clickable="true"/></hierarchy>')]:
            with self.assertRaises(adapter.Rejected):adapter.inspect(wrong)
    def test_mixed_half_kg_steps_remain_readable_after_page_scroll(self):
        self.assertEqual(adapter.inspect(fixture((8.5,9,9.5,10,11,12,13,14,15)))['current_kg'],11)
    def test_bad_values_and_non_numeric_scroll_children_are_rejected(self):
        for value in ['nan','inf','0','111','16.2','-16']:
            with self.assertRaises(adapter.Rejected):adapter.number(value)
        with self.assertRaises(adapter.Rejected):adapter.inspect(fixture().replace('content-desc="16"','content-desc="Befehl"'))

    def test_focus_reads_current_displays_not_historical_anr_dump(self):
        device=adapter.Device('adb','test')
        current=('WINDOW MANAGER DISPLAY CONTENTS\n Display: mDisplayId=0\n mCurrentFocus=Window{u0 '+adapter.PACKAGE+'/'+adapter.PACKAGE+'.MainActivity}').encode()
        historical=b'mCurrentFocus=null\n'+current
        with patch.object(device,'run',side_effect=lambda *cmd: current if cmd==('shell','dumpsys','window','displays') else historical) as run:
            device.focus();self.assertEqual(run.call_args.args,('shell','dumpsys','window','displays'))
        with patch.object(device,'run',return_value=b'mCurrentFocus=Window{u0 com.spotify.music/com.spotify.music.SpotifyMainActivity}'):
            with self.assertRaises(adapter.Rejected):device.focus()

    def test_preview_mode_never_sends_input_or_pushes_code(self):
        class Fake:
            calls=[]
            def __init__(self,*args):pass
            def run(self,*args,**kwargs):self.calls.append(args);return b'2000'
            def read(self):return adapter.inspect(fixture())
        stream=io.StringIO()
        with patch.object(adapter,'Device',Fake),patch.object(sys,'argv',['adapter','--serial','test','--target-kg','16','--expected-kg','18']),contextlib.redirect_stdout(stream):adapter.main()
        self.assertFalse(json.loads(stream.getvalue())['action_issued']);self.assertEqual(Fake.calls,[('shell','id','-u')])

    def test_unknown_gesture_outcome_is_not_retried(self):
        class Fake:
            gestures=0
            def __init__(self,*args):pass
            def focus(self):pass
            def read(self):
                state=adapter.inspect(fixture());state['read_at']=adapter.time.monotonic();return state
            def run(self,*args,**kwargs):
                if 'app_process' in args:
                    Fake.gestures+=1;raise adapter.subprocess.CalledProcessError(1,args)
                return b'2000'
        with tempfile.TemporaryDirectory() as temporary:
            jar=Path(temporary)/'own.jar';jar.touch();stream=io.StringIO()
            with patch.object(adapter,'Device',Fake),patch.object(sys,'argv',['adapter','--serial','test','--target-kg','16','--expected-kg','18','--apply','--gesture-jar',str(jar)]),contextlib.redirect_stdout(stream):adapter.main()
        report=json.loads(stream.getvalue());self.assertEqual(Fake.gestures,1);self.assertEqual(report['error'],'drag_outcome_unknown_no_retry');self.assertFalse(report['load_activated'])

if __name__=='__main__':unittest.main()
