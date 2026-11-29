#!/usr/bin/env python3
"""Run against an authorized emulator. Capture real app screens, never fixtures."""
import json, os, re, shlex, subprocess, time, xml.etree.ElementTree as ET
from pathlib import Path
OUT=Path(os.environ.get('EAGLEPORT_EVIDENCE','artifacts/android'))
OUT.mkdir(parents=True,exist_ok=True)
PACKAGE='com.eagleport.launcher'
results=[]
def adb(*args, check=True):
    return subprocess.run(['adb',*map(str,args)],check=check,stdout=subprocess.PIPE,stderr=subprocess.PIPE).stdout

def shell(*args):return adb('shell',shlex.join(map(str,args))).decode(errors='replace')
def screen(name):
    time.sleep(.6)
    (OUT/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def nodes():
    for attempt in range(6):
        shell('rm','-f','/sdcard/eagleport-window.xml')
        shell('uiautomator','dump','--compressed','/sdcard/eagleport-window.xml')
        raw=adb('exec-out','cat','/sdcard/eagleport-window.xml',check=False)
        try:
            tree=ET.fromstring(raw)
            if any(n.get('package')=='android' and "Pixel Launcher isn" in n.get('text','') for n in tree.iter('node')):
                close=next((n for n in tree.iter('node') if n.get('package')=='android' and n.get('text','').casefold()=='close app'),None)
                if close is not None:
                    x1,y1,x2,y2=map(int,re.findall(r'\d+',close.get('bounds')));shell('input','tap',(x1+x2)//2,(y1+y2)//2);time.sleep(.7);continue
            cling=next((n for n in tree.iter('node') if n.get('package')=='android' and n.get('resource-id')=='android:id/ok' and n.get('text','').casefold()=='got it'),None)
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
def start():
    for attempt in range(4):
        shell('am','start','-W','-n',PACKAGE+'/.MainActivity');time.sleep(2)
        activities=shell('dumpsys','activity','activities')
        if any(PACKAGE in line for line in activities.splitlines() if 'ResumedActivity' in line or 'topResumedActivity' in line):break
        time.sleep(2)
    # Android's first-use immersive-mode education is a real system overlay.
    if find('Got it') is not None:tap('Got it');time.sleep(.5)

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

def extra_customization():
    import struct,zlib
    # Real local image input for Android's picker; this fixture is never bundled in the APK.
    width,height=240,480
    raw=b''.join(b'\x00'+bytes([15,70+y//4,190])*width for y in range(height))
    def chunk(kind,data):
        return struct.pack('!I',len(data))+kind+data+struct.pack('!I',zlib.crc32(kind+data)&0xffffffff)
    image=OUT/'wallpaper-fixture.png'
    image.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!2I5B',width,height,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b''))
    shell('mkdir','-p','/sdcard/Pictures')
    adb('push',str(image),'/sdcard/Pictures/EaglePort-verification.png')
    shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file:///sdcard/Pictures/EaglePort-verification.png')
    time.sleep(2)
    swipe(420,410,70,410);expect('Phone Status');tap('Launcher Settings',True,True)
    tap('Ocean Glass',True,'up');tap('Emerald Glass');time.sleep(.3)
    assert saved_preference('theme')=='emerald'
    screen('17-emerald-theme')
    tap('Emerald Glass',True);tap('Ocean Glass')
    tap_description('Light appearance',True)
    assert saved_preference('light')=='true'
    screen('18-light-appearance')
    tap_description('Light appearance')
    assert saved_preference('light')=='false'
    results.append({'assertion':'native theme changes apply and persist without leaving settings','result':'pass'})
    tap('Choose a photo',False,True);time.sleep(1)
    selected=False
    for attempt in range(8):
        root=nodes()
        candidates=[n for n in root.iter('node') if (n.get('clickable')=='true' and 'photo taken' in n.get('content-desc','').casefold()) or n.get('resource-id','').endswith('/icon_thumbnail') or n.get('resource-id','').endswith('/thumbnail')]
        if candidates:
            node=candidates[0];x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
            shell('input','tap',(x1+x2)//2,(y1+y2)//2);selected=True;break
        time.sleep(.7)
    assert selected,'Android photo picker did not expose the injected image'
    for attempt in range(8):
        if saved_preference('custom_wall')=='true':break
        time.sleep(.5)
    assert saved_preference('custom_wall')=='true','Chosen wallpaper was not saved'
    assert len(adb('exec-out','run-as',PACKAGE,'cat','files/wallpaper-v1.webp'))>0
    screen('14-photo-wallpaper')
    # Touch inside the track's start padding to select the exact 0% endpoint.
    tap_description('Wallpaper opacity',True)
    for node in nodes().iter('node'):
        if node.get('package')==PACKAGE and node.get('content-desc')=='Wallpaper opacity':
            x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
            shell('input','tap',x1+2,(y1+y2)//2);break
    time.sleep(.4)
    assert saved_preference('wall_opacity')=='0','Wallpaper opacity did not reach zero'
    screen('15-wallpaper-zero-opacity')
    results.append({'assertion':'Android photo picker, wallpaper import and zero opacity','result':'pass'})
    current='Balanced Mode'
    for value,label in [('lite','Lite Mode'),('rich','Rich Mode'),('custom','Custom Mode'),('balanced','Balanced Mode')]:
        tap(current,True,True);tap(label);time.sleep(.4)
        assert saved_preference('performance')==value,'Profile did not persist: '+value
        current=label
    results.append({'assertion':'all four performance profiles render and persist','result':'pass'})
    tap('Balanced Mode',True);tap('Lite Mode')
    tap_description('Home widgets',True)
    assert saved_preference('feature_widgets')=='false'
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.8)
    assert not any(n.get('content-desc')=='Battery. Open Phone Status' for n in nodes().iter('node'))
    screen('16-lite-widgets-disabled')
    results.append({'assertion':'Lite Mode optionally hides Home widgets','result':'pass'})
    swipe(420,410,70,410);tap('Launcher Settings',True,True)
    tap_description('Home widgets',True)
    tap('Lite Mode',True,'up');tap('Balanced Mode')
    # Keep the file, but restore the approved gradient for the remaining screenshots.
    tap('Restore default wallpaper',False,'up')
    assert saved_preference('custom_wall')=='false'
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.7)


def main():
    shell('settings','put','secure','immersive_mode_confirmations','confirmed')
    shell('settings','put','secure','show_ime_with_hard_keyboard','1')
    shell('wm','size','480x960');shell('wm','density','200')
    shell('settings','put','system','screen_off_timeout','1800000')
    shell('input','keyevent','KEYCODE_WAKEUP');shell('wm','dismiss-keyguard')
    shell('pm','clear',PACKAGE);start();expect('Welcome to EaglePort OS');screen('01-welcome')
    tap('Skip',True,True);time.sleep(.5)
    screen('02-home')
    # Populate nine Home shortcuts from the real catalog using the application's
    # persistent component IDs captured in the library, not fictional app records.
    swipe(240,520,240,300);time.sleep(.5)
    tap('Search installed apps…');shell('input','text','Settings');time.sleep(.4)
    # The fixture is fixed at 480x960/200dpi. Tap the first filtered cell
    # immediately; slow UIAutomator dumps can exceed the product's 10s timer.
    shell('input','tap',75,170);time.sleep(.7)
    launched=json.loads(saved_preference('history') or '[]')
    assert launched,'No installed-app launch was recorded'
    launched_package=launched[0].split('/')[0]
    assert launched_package in shell('dumpsys','activity','activities'), 'Recorded application did not enter Android activity history'
    results.append({'assertion':'real installed app launches and enters history','result':'pass','package':launched_package})
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.6)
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
            shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(1.5)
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
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.5)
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
    tap('Search installed apps…');time.sleep(.5);screen('12-eagle-keyboard')
    for attempt in range(4):
        tree=nodes();grid=next(n for n in tree.iter('node') if n.get('package')==PACKAGE and n.get('class')=='android.widget.GridView')
        ime_top=list(map(int,re.findall(r'\d+',grid.get('bounds'))))[3]
        if ime_top<760:break
        shell('input','tap',100,70);time.sleep(1)
    (OUT/'input-method-state.txt').write_text(shell('dumpsys','input_method'))
    assert ime_top<760,'IME did not resize the fixture; refusing to tap launcher navigation as keyboard keys'
    density=int(re.findall(r'\d+',shell('wm','density'))[-1])/160
    width=int(re.findall(r'(\d+)x(\d+)',shell('wm','size'))[-1][0])
    rows=['qwertyuiop','asdfghjkl','⇧zxcvbnm⌫']
    # UIAutomator's active-window dump omits the separate IME window. Its top
    # is the resized library boundary; key geometry comes from the actual IME.
    for key in 'camera':
        row=next(i for i,r in enumerate(rows) if key in r);col=rows[row].index(key)
        x=4*density+(col+.5)*(width-8*density)/len(rows[row]);y=ime_top+6*density+(row+.5)*240*density/4
        shell('input','tap',round(x),round(y));time.sleep(.1)
    time.sleep(.3)
    assert any(n.get('class')=='android.widget.EditText' and 'camera' in n.get('text','').lower() for n in nodes().iter('node'))
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.3)
    results.append({'assertion':'optional keyboard enables and renders','result':'pass'})
    if int(shell('getprop','ro.build.version.sdk'))==35:
        # Exercise native preview entry points while retaining settings context.
        shell('am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.6)
        swipe(420,410,70,410);tap('Launcher Settings',True,True)
        for category,preview,title in [('Home Screen','Preview Home layout','Home layout'),('App Library','Preview Library layout','Library layout'),('Control Center','Preview Control Center','Control Center layout'),('Recent Apps','Preview Recent Apps','Recent Apps layout')]:
            tap(category,False,True);tap(preview,False,True);expect(title);screen('preview-'+category.lower().replace(' ','-'));tap('Close');shell('input','keyevent','KEYCODE_BACK');time.sleep(.3)
        results.append({'assertion':'native page previews open and restore settings context','result':'pass'})
        # Real long presses add three installed apps to the six seeded shortcuts.
        for label in ['Clock','Contacts','Drive']:
            shell('am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.5)
            swipe(240,520,240,300);tap('Search installed apps…');shell('input','text',label);time.sleep(.2)
            shell('input','swipe',75,170,75,170,750);time.sleep(.3)
            tap('Add to Home')
        assert len(json.loads(saved_preference('home_apps')))==9
        shell('am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.5)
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
    assert 'FATAL EXCEPTION' not in logs,logs
    results.append({'assertion':'no fatal Android runtime exceptions','result':'pass'})

# Refuse before changing resolution, settings, app data, or taking screenshots.
assert shell('getprop','ro.kernel.qemu').strip()=='1' or shell('getprop','ro.boot.qemu').strip()=='1', 'This smoke driver only operates on an Android emulator'
try:main()
finally:
    screen('last-state')
    (OUT/'assertions.json').write_text(json.dumps(results,indent=2))
    (OUT/'logcat.txt').write_text(shell('logcat','-d','-t','1000'))
    (OUT/'app-errors.txt').write_text(shell('logcat','-d','-s','AndroidRuntime:E','EaglePort:E'))
    (OUT/'preferences.xml').write_bytes(adb('exec-out','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml',check=False))
    shell('uiautomator','dump','/sdcard/eagleport-final.xml')
    (OUT/'last-ui.xml').write_bytes(adb('exec-out','cat','/sdcard/eagleport-final.xml'))
