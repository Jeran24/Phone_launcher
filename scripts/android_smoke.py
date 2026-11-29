#!/usr/bin/env python3
"""Run against an authorized emulator. Capture real app screens, never fixtures."""
import json, os, re, shlex, subprocess, time, xml.etree.ElementTree as ET
from pathlib import Path
OUT=Path(os.environ.get('EAGLEPORT_EVIDENCE','artifacts/android'))
OUT.mkdir(parents=True,exist_ok=True)
PACKAGE='com.eagleport.launcher'
results=[]
def adb(*args, check=True):
    timeout=45 if len(args)>1 and args[0]=='shell' and 'uiautomator' in str(args[1]) else 120
    return subprocess.run(['adb',*map(str,args)],check=check,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=timeout).stdout

def shell(*args):return adb('shell',shlex.join(map(str,args))).decode(errors='replace')
def screen(name):
    time.sleep(.6)
    (OUT/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def nodes():
    raw=b'No window hierarchy capture completed'
    for attempt in range(6):
        shell('rm','-f','/sdcard/eagleport-window.xml')
        try:shell('uiautomator','dump','--compressed','/sdcard/eagleport-window.xml')
        except (subprocess.CalledProcessError,subprocess.TimeoutExpired) as error:
            with (OUT/'hierarchy-capture-retries.txt').open('a') as report:report.write(str(error)+'\n')
            time.sleep(.6);continue
        raw=adb('exec-out','cat','/sdcard/eagleport-window.xml',check=False)
        try:
            tree=ET.fromstring(raw)
            if any(n.get('package')=='android' and "Pixel Launcher isn" in n.get('text','') for n in tree.iter('node')):
                close=next((n for n in tree.iter('node') if n.get('package')=='android' and n.get('text','').casefold()=='close app'),None)
                if close is not None:
                    x1,y1,x2,y2=map(int,re.findall(r'\d+',close.get('bounds')));shell('input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.7);continue
            cling=next((n for n in tree.iter('node') if n.get('package') in ('android','com.android.systemui') and n.get('resource-id') in ('android:id/ok','com.android.systemui:id/ok') and n.get('text','').casefold()=='got it'),None)
            if cling is not None:
                x1,y1,x2,y2=map(int,re.findall(r'\d+',cling.get('bounds')))
                shell('input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.5);continue
            return tree
        except ET.ParseError:time.sleep(.6)
    raise AssertionError('Android UI hierarchy was not ready: '+raw[:200].decode(errors='replace'))
def find(text, partial=False):
    for node in nodes().iter('node'):
        value=node.get('text','').casefold(); wanted=text.casefold()
        if (wanted in value if partial else wanted==value):return node
    return None
def tap(text, partial=False, scroll=False):
    import re
    for attempt in range(12 if scroll else 1):
        node=find(text,partial)
        if node is not None:
            x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
            if y2>y1 and x2>x1:
                shell('input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.45);return
        if scroll:
            if scroll=='up':shell('input','swipe',240,300,240,730,250)
            else:shell('input','swipe',240,730,240,300,250)
            time.sleep(.3)
    raise AssertionError('Missing control: '+text)
def expect(text,partial=False):
    found=False
    for attempt in range(4):
        if find(text,partial) is not None:found=True;break
        time.sleep(.5)
    assert found,'Missing visible text '+text
    results.append({'assertion':text,'result':'pass'})
def swipe(x1,y1,x2,y2):shell('input','swipe',x1,y1,x2,y2,260);time.sleep(.5)
def tap_library_entry(label=None,long_press=False):
    for attempt in range(4):
        root=nodes()
        grid=next((n for n in root.iter('node') if n.get('package')==PACKAGE and n.get('class')=='android.widget.GridView'),None)
        if grid is not None:
            for cell in grid:
                if label is not None and cell.get('content-desc')!=label:continue
                x1,y1,x2,y2=map(int,re.findall(r'\d+',cell.get('bounds')))
                if x2>x1 and y2>y1:
                    x,y=(x1+x2)//2,(y1+y2)//2
                    if long_press:shell('input','swipe',x,y,x,y,750)
                    else:shell('input','tap',x,y)
                    time.sleep(.8);return
        time.sleep(.5)
    raise AssertionError('No visible installed-app cell: '+str(label))
def start():
    for attempt in range(4):
        shell('am','start','-W','-n',PACKAGE+'/.MainActivity');time.sleep(2)
        activities=shell('dumpsys','activity','activities')
        if any(PACKAGE in line for line in activities.splitlines() if 'ResumedActivity' in line or 'topResumedActivity' in line):break
        time.sleep(2)
    # Android's first-use immersive-mode education is a real system overlay.
    if find('Got it') is not None:tap('Got it');time.sleep(.5)

def open_home():
    for attempt in range(3):
        shell('input','keyevent','KEYCODE_HOME');time.sleep(.8)
        root=nodes()
        if any(n.get('package')==PACKAGE and n.get('content-desc')=='Home application grid' for n in root.iter('node')):return
    (OUT/'failed-home-transition.txt').write_text(shell('dumpsys','activity','activities'))
    raise AssertionError('Android Home intent did not reach the launcher Home grid')

def saved_preference(key):
    root=ET.fromstring(adb('exec-out','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml'))
    node=next((n for n in root if n.get('name')==key),None)
    return None if node is None else node.get('value',node.text)

def tap_description(description,scroll=False):
    for attempt in range(16 if scroll else 1):
        for node in nodes().iter('node'):
            if node.get('package')==PACKAGE and node.get('content-desc')==description:
                x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
                if y2-y1>=40 and y2<870:
                    shell('input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.5);return
        if scroll:swipe(240,730,240,360)
    raise AssertionError('Missing accessible control '+description)

def zone_bounds(description):
    root=nodes()
    node=next(n for n in root.iter('node') if n.get('package')==PACKAGE and n.get('content-desc')==description)
    bounds=list(map(int,re.findall(r'\d+',node.get('bounds'))))
    x1,y1,x2,y2=bounds
    if x2>x1 and y2>y1:return bounds
    # Android8 UIAutomator clips compatibility-scaled bottom bounds to zero.
    # Use logical input coordinates; the ensuing page assertion still requires
    # the real launcher gesture handler to accept this swipe.
    assert int(shell('getprop','ro.build.version.sdk'))<30,'Bottom gesture zone unexpectedly has no bounds'
    width,height=map(int,re.findall(r'(\d+)x(\d+)',shell('wm','size'))[-1])
    density=int(re.findall(r'\d+',shell('wm','density'))[-1])
    zone={'Back':0,'Home':1,'Recent Apps':2}[description]
    return [width*zone//3,height-round(48*density/160),width*(zone+1)//3,height]

def main():
    shell('settings','put','secure','immersive_mode_confirmations','confirmed')
    shell('settings','put','secure','show_ime_with_hard_keyboard','1')
    shell('wm','size','480x960');shell('wm','density','200')
    shell('settings','put','system','screen_off_timeout','1800000')
    shell('input','keyevent','KEYCODE_WAKEUP');shell('wm','dismiss-keyguard')
    shell('pm','clear',PACKAGE);start();expect('Welcome to EaglePort OS');screen('01-welcome')
    tap('Skip',True,True);time.sleep(.5)
    shell('cmd','package','set-home-activity',PACKAGE+'/.MainActivity')
    screen('02-home')
    # Populate nine Home shortcuts from the real catalog using the application's
    # persistent component IDs captured in the library, not fictional app records.
    swipe(240,520,240,300);time.sleep(.5)
    tap('Search installed apps…');shell('input','text','Calendar');time.sleep(.4)
    tap_library_entry('Calendar')
    launched=json.loads(saved_preference('history') or '[]')
    assert launched,'No installed-app launch was recorded'
    launched_package=launched[0].split('/')[0]
    assert launched_package in shell('dumpsys','activity','activities'), 'Recorded application did not enter Android activity history'
    results.append({'assertion':'real installed app launches and enters history','result':'pass','package':launched_package})
    open_home()
    screen('02-home-before-recents')
    x1,y1,x2,y2=zone_bounds('Recent Apps');swipe((x1+x2)//2,(y1+y2)//2,(x1+x2)//2,(y1+y2)//2-120)
    expect('Recent Apps');expect('Reopen application');screen('03-recents')
    x1,y1,x2,y2=zone_bounds('Home');swipe((x1+x2)//2,(y1+y2)//2,(x1+x2)//2,(y1+y2)//2-120)
    swipe(80,410,420,410);expect('Notifications');screen('04-notifications')
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.5)
    swipe(240,35,240,240);expect('Control Center');screen('05-control-center')
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.5)
    swipe(420,410,70,410);expect('Phone Status');screen('06-phone-status')
    tap('Launcher Settings',True,True);expect('Launcher Settings');screen('07-settings-index')
    tap('Search launcher settings');shell('input','text','Performance');time.sleep(.3)
    tap('Performance and Optimization',False,True);time.sleep(.4);screen('08-performance-dashboard')
    current='Automatic Optimization'
    for label,value in [('Maximum Performance','performance'),('Battery Saver','battery'),('Balanced','balanced'),('Maximum Visual Quality','quality'),('Custom','custom'),('Automatic Optimization','auto')]:
        tap(current,True,True);tap(label);time.sleep(.4)
        assert saved_preference('performance')==value
        current=label
    results.append({'assertion':'six performance profiles persist','result':'pass'})
    # Equal scripted workloads, with reset frame counters for each selected mode.
    # Kept on the newest and low-RAM emulators to avoid redundant CI profiling.
    profile_metrics=[]
    if int(shell('getprop','ro.build.version.sdk')) in (26,35):
        for label,value in [('Maximum Performance','performance'),('Battery Saver','battery'),('Balanced','balanced'),('Maximum Visual Quality','quality'),('Custom','custom'),('Automatic Optimization','auto')]:
            tap(current,True,True);tap(label);time.sleep(.5);current=label
            open_home()
            shell('am','force-stop',PACKAGE)
            cold=shell('am','start','-W','-n',PACKAGE+'/.MainActivity');time.sleep(1.6)
            warm=shell('am','start','-W','-n',PACKAGE+'/.MainActivity');time.sleep(.3)
            shell('dumpsys','gfxinfo',PACKAGE,'reset')
            for repeat in range(3):
                swipe(420,410,70,410);shell('input','keyevent','KEYCODE_BACK');time.sleep(.2)
                swipe(80,410,420,410);shell('input','keyevent','KEYCODE_BACK');time.sleep(.2)
                swipe(240,35,240,240);shell('input','keyevent','KEYCODE_BACK');time.sleep(.2)
            (OUT/f'profile-{value}-startup.txt').write_text('COLD\n'+cold+'\nWARM\n'+warm)
            (OUT/f'profile-{value}-frames.txt').write_text(shell('dumpsys','gfxinfo',PACKAGE))
            (OUT/f'profile-{value}-memory.txt').write_text(shell('dumpsys','meminfo',PACKAGE))
            (OUT/f'profile-{value}-cpu.txt').write_text(shell('dumpsys','cpuinfo'))
            screen(f'profile-{value}-home')
            swipe(420,410,70,410);tap('Launcher Settings',True,True);tap('Performance and Optimization',False,True);time.sleep(.3)
        results.append({'assertion':'six reset-counter profile workloads measured','result':'pass'})
    if int(shell('getprop','ro.build.version.sdk'))==35:
        for name,key,low,high in [('Glass rendering quality','glass_quality','Flat','Layered'),('Gradient complexity','gradient_quality','Solid colors','Layered gradients'),('Shadow quality','shadow_quality','Off','High')]:
            tap_description(name+' selection',True);tap(low)
            assert saved_preference(key)=='off'
            tap_description(name+' selection',True);tap(high)
            assert saved_preference(key)=='high'
        results.append({'assertion':'glass, gradient and shadow limits persist through native selectors','result':'pass'})
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.5)
    # Fresh settings entry clears search because the index has been recreated.
    tap('App Library',False,'up');time.sleep(.3)
    for attempt in range(12):
        root=nodes();sliders=[n for n in root.iter('node') if n.get('class')=='android.widget.SeekBar' and n.get('content-desc')=='Home icon size (dp)']
        if sliders:
            bounds=list(map(int,re.findall(r'\d+',sliders[0].get('bounds'))))
            if bounds[3]-bounds[1]>=40 and bounds[3]<870:break
        swipe(240,730,240,420)
    assert sliders
    x1,y1,x2,y2=bounds
    before=[n.get('bounds') for n in root.iter('node') if 'Home icon size' in n.get('text','')]
    shell('input','swipe',x1+20,(y1+y2)//2,x2-25,(y1+y2)//2,650);time.sleep(.5)
    after=[n.get('bounds') for n in nodes().iter('node') if 'Home icon size' in n.get('text','')]
    assert before==after,'Settings position changed after immersive preview'
    results.append({'assertion':'slider edit preserves settings position','result':'pass'})
    screen('09-application-customization')
    open_home()
    swipe(240,520,240,300);tap('Search installed apps…');shell('input','text','Settings');time.sleep(.4)
    screen('10-library-keyboard') # keep Library active; Back may legitimately leave it when an IME is already hidden
    time.sleep(10.5)
    assert sum(1 for n in nodes().iter('node') if n.get('package')==PACKAGE and n.get('content-desc') not in ('','Back','Home','Recent Apps'))>=2 # full list restored; Settings can be below the viewport
    edit_fields=[n for n in nodes().iter('node') if n.get('package')==PACKAGE and n.get('class')=='android.widget.EditText']
    assert edit_fields,'Inactivity test unexpectedly left Library'
    assert not any(n.get('text')=='Settings' for n in edit_fields)
    results.append({'assertion':'library search clears after ten seconds','result':'pass'})
    screen('11-library')
    # Exercise the optional Android input method without collecting typed content.
    shell('ime','enable',PACKAGE+'/.EagleKeyboard');shell('ime','set',PACKAGE+'/.EagleKeyboard')
    tap('Search installed apps…');time.sleep(.5)
    for attempt in range(4):
        tree=nodes();grid=next(n for n in tree.iter('node') if n.get('package')==PACKAGE and n.get('class')=='android.widget.GridView')
        ime_top=list(map(int,re.findall(r'\d+',grid.get('bounds'))))[3]
        if ime_top<760:break
        shell('input','tap',100,70);time.sleep(1)
    (OUT/'input-method-state.txt').write_text(shell('dumpsys','input_method'))
    (OUT/'keyboard-window-state.txt').write_text(shell('dumpsys','window','windows'))
    assert ime_top<760,'IME did not resize the fixture; refusing to tap launcher navigation as keyboard keys'
    for attempt in range(5):
        geometry=shell('logcat','-d','-s','EaglePortKeyboardLayout:D','*:S')
        entries=re.findall(r'keysBottom=(\d+) contentBottom=(\d+) windowKeysBottom=(\d+) safeWindowBottom=(\d+)',geometry)
        if entries:
            bottom,content,window_bottom,safe=map(int,entries[-1])
            if bottom<=content and window_bottom<=safe:break
        time.sleep(.4)
    (OUT/'keyboard-geometry.txt').write_text(geometry)
    assert entries and bottom<=content and window_bottom<=safe,'Keyboard bottom row is clipped or overlaps Android navigation'
    row_geometry=re.findall(r'screenTop=(\d+) rowTop=(\d+) rowHeight=(\d+)',geometry)
    assert row_geometry,'Keyboard did not report its measured key-row position'
    keyboard_top,row_top,row_height=map(int,row_geometry[-1])
    screen('12-eagle-keyboard')
    results.append({'assertion':'keyboard bottom row stays above system navigation controls','result':'pass'})
    density=int(re.findall(r'\d+',shell('wm','density'))[-1])/160
    width=int(re.findall(r'(\d+)x(\d+)',shell('wm','size'))[-1][0])
    rows=['qwertyuiop','asdfghjkl','⇧zxcvbnm⌫']
    # UIAutomator's active-window dump omits the separate IME window. Its top
    # is the resized library boundary; key geometry comes from the actual IME.
    for key in 'camera':
        row=next(i for i,r in enumerate(rows) if key in r);col=rows[row].index(key)
        x=4*density+(col+.5)*(width-8*density)/len(rows[row]);y=keyboard_top+row_top+(row+.5)*row_height
        shell('input','tap',round(x),round(y));time.sleep(.1)
    time.sleep(.3)
    # Change the emulator's battery service to exercise a real system broadcast;
    # restore its normal value before further screenshots and measurements.
    try:
        shell('dumpsys','battery','set','level','77');time.sleep(.4)
        assert any(n.get('class')=='android.widget.EditText' and n.get('focused')=='true' and 'camera' in n.get('text','').lower() for n in nodes().iter('node')), 'Keyboard text or focus was lost during a battery update'
    finally:shell('dumpsys','battery','reset')
    results.append({'assertion':'battery updates preserve active keyboard input','result':'pass'})
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.3)
    results.append({'assertion':'optional keyboard enables and renders','result':'pass'})
    if int(shell('getprop','ro.build.version.sdk'))==35:
        # Exercise native preview entry points while retaining settings context.
        open_home()
        swipe(420,410,70,410);tap('Launcher Settings',True,True)
        for category,preview,title in [('Home Screen','Preview Home layout','Home layout'),('App Library','Preview Library layout','Library layout'),('Control Center','Preview Control Center','Control Center layout'),('Recent Apps','Preview Recent Apps','Recent Apps layout')]:
            tap(category,False,True);tap(preview,False,True);expect(title);screen('preview-'+category.lower().replace(' ','-'));tap('Close');shell('input','keyevent','KEYCODE_BACK');time.sleep(.3)
        results.append({'assertion':'native page previews open and restore settings context','result':'pass'})
        tap('Appearance',False,'up');tap('Custom accent color',False,True)
        original=int(saved_preference('accent') or '0')
        area=next(n for n in nodes().iter('node') if n.get('content-desc')=='Saturation and brightness color area')
        x1,y1,x2,y2=map(int,re.findall(r'\d+',area.get('bounds')))
        swipe(x1+(x2-x1)//3,y1+(y2-y1)//3,x1+2*(x2-x1)//3,y1+(y2-y1)//2)
        assert int(saved_preference('accent'))!=original
        screen('accent-color-picker');tap('Cancel')
        assert int(saved_preference('accent'))==original
        tap('Custom accent color');tap_description('Select color #18E2AA',True);tap('Apply')
        assert int(saved_preference('accent'))==-15146326
        assert '#18E2AA' in json.loads(saved_preference('recent_colors'))
        tap('Custom accent color');tap('Reset');assert saved_preference('accent')=='0'
        shell('input','keyevent','KEYCODE_BACK')
        results.append({'assertion':'native color drag, cancel, preset apply, recent color and reset','result':'pass'})
        # Real long presses add three installed apps to the six seeded shortcuts.
        for label in ['Clock','Contacts','Drive','Calculator','Calendar','Maps','Photos','Settings']:
            if len(json.loads(saved_preference('home_apps')))==9:break
            open_home()
            swipe(240,520,240,300);tap('Search installed apps…');shell('input','text',label);time.sleep(.2)
            tap_library_entry(label,long_press=True)
            if find('Add to Home') is not None:tap('Add to Home')
            else:shell('input','keyevent','KEYCODE_BACK')
        assert len(json.loads(saved_preference('home_apps')))==9
        open_home()
        shell('wm','size','320x568');shell('wm','density','160')
        for scale in ['1.0','1.6','2.0']:
            shell('settings','put','system','font_scale',scale);time.sleep(1.5);start()
            root=nodes();grid=next(n for n in root.iter('node') if n.get('content-desc')=='Home application grid');dock=next(n for n in root.iter('node') if n.get('content-desc')=='Application dock')
            gx1,gy1,gx2,gy2=map(int,re.findall(r'\d+',grid.get('bounds')));dx1,dy1,dx2,dy2=map(int,re.findall(r'\d+',dock.get('bounds')))
            cells=list(grid);assert len(cells)==9,'Home does not expose all nine apps'
            assert gy2<=dy1,'Home grid overlaps dock'
            for cell in cells:
                x1,y1,x2,y2=map(int,re.findall(r'\d+',cell.get('bounds')))
                assert gx1<=x1<x2<=gx2 and gy1<=y1<y2<=gy2,'Home app outside its grid'
                assert y2-y1>=46,'Home touch target collapsed below usable height'
            assert not any(n.get('package')==PACKAGE and n.get('class')=='android.widget.ScrollView' for n in root.iter('node'))
            screen('home-nine-apps-font-'+scale)
        shell('settings','put','system','font_scale','1.0');shell('wm','size','480x960');shell('wm','density','200');time.sleep(1)
        results.append({'assertion':'nine Home apps fit compact display at three font scales without scrolling or dock overlap','result':'pass'})
    shell('am','force-stop',PACKAGE);start();assert find('Welcome to EaglePort OS') is None
    results.append({'assertion':'onboarding persists after restart','result':'pass'})
    if Path('apk/app-debug.apk').exists():
        previous=saved_preference('home_icon');adb('install','-r','apk/app-debug.apk');start();assert saved_preference('home_icon')==previous
        results.append({'assertion':'signed same-build reinstall preserves settings','result':'pass'})
    shell('cmd','package','set-home-activity',PACKAGE+'/.MainActivity');shell('input','keyevent','KEYCODE_HOME');time.sleep(.5)
    assert PACKAGE in shell('cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.HOME')
    results.append({'assertion':'default Android Home selection','result':'pass'})
    for width,height,density in [(480,960,200),(720,1280,280),(1080,2400,420),(1600,2560,240)]:
        shell('wm','size',f'{width}x{height}');shell('wm','density',density);time.sleep(1);start();screen(f'home-{width}x{height}')
        (OUT/f'memory-{width}x{height}.txt').write_text(shell('dumpsys','meminfo',PACKAGE))
        (OUT/f'frames-{width}x{height}.txt').write_text(shell('dumpsys','gfxinfo',PACKAGE))
    logs=shell('logcat','-d','-s','AndroidRuntime:E','EaglePort:E');(OUT/'runtime-errors.txt').write_text(logs)
    assert not re.search(r'Process: '+re.escape(PACKAGE)+r'(?:,|\s)',logs),logs
    results.append({'assertion':'no fatal launcher Java runtime exceptions','result':'pass'})

# Refuse before changing resolution, settings, app data, or taking screenshots.
assert shell('getprop','ro.kernel.qemu').strip()=='1' or shell('getprop','ro.boot.qemu').strip()=='1', 'This smoke driver only operates on an Android emulator'
try:main()
finally:
    screen('last-state')
    (OUT/'assertions.json').write_text(json.dumps(results,indent=2))
    (OUT/'logcat.txt').write_text(shell('logcat','-d','-t','1000'))
    (OUT/'app-errors.txt').write_text(shell('logcat','-d','-s','AndroidRuntime:E','EaglePort:E'))
    (OUT/'gestures.txt').write_text(shell('logcat','-d','-s','EaglePortGesture:D','*:S'))
    (OUT/'preferences.xml').write_bytes(adb('exec-out','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml',check=False))
    shell('uiautomator','dump','/sdcard/eagleport-final.xml')
    (OUT/'last-ui.xml').write_bytes(adb('exec-out','cat','/sdcard/eagleport-final.xml'))
