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
    shell('am','start','-n',PACKAGE+'/.MainActivity');time.sleep(2)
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
    shell('wm','size','480x960');shell('wm','density','200')
    shell('settings','put','system','screen_off_timeout','1800000')
    shell('input','keyevent','KEYCODE_WAKEUP');shell('wm','dismiss-keyguard')
    shell('pm','clear',PACKAGE);start();expect('Welcome to EaglePort OS');screen('01-welcome')
    tap('Continue',True,True);expect('Six simple gestures');screen('02-gesture-guide')
    tap('Continue',True,True);expect('Choose your atmosphere')
    tap('Continue',True,True);expect('Find your balance')
    tap('Continue',True,True);expect('Notifications, together')
    tap('Continue',True,True);expect('Keep Android security')
    tap('Continue',True,True);expect('Set your default launcher')
    tap('Continue',True,True);tap('Get Started',True,True);screen('03-home')
    # Main gestures away from scrollable cards, sliders and text inputs.
    swipe(420,410,70,410);expect('Phone Status');screen('04-phone-status')
    tap('Launcher Settings',True,True);expect('Launcher Settings');screen('05-settings')
    # A settings edit must preserve the same scroll offset and preference on relaunch.
    import re
    # Ensure the complete slider is visible, rather than stopping at its label.
    slider=None
    for attempt in range(18):
        root=nodes()
        for node in root.iter('node'):
            if node.get('class')=='android.widget.SeekBar' and 'Home icon size' in node.get('content-desc',''):
                bounds=list(map(int,re.findall(r'\d+',node.get('bounds'))))
                if len(bounds)==4 and bounds[3]-bounds[1]>=40 and bounds[3]<870:
                    slider=node;break
        if slider is not None:break
        swipe(240,730,240,420)
    assert slider is not None,'Home icon slider was not visible'
    before=[n.get('bounds') for n in root.iter('node') if 'Home icon size' in n.get('text','')]
    x1,y1,x2,y2=map(int,re.findall(r'\d+',slider.get('bounds')))
    shell('input','tap',int(x1+(x2-x1)*.8),(y1+y2)//2)
    after=[n.get('bounds') for n in nodes().iter('node') if 'Home icon size' in n.get('text','')]
    assert before==after,'Setting jumped after slider edit'
    results.append({'assertion':'settings slider preserves scroll','result':'pass'})
    # Back returns to Phone Status rather than Home.
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.4);expect('Phone Status')
    swipe(70,410,420,410);expect('Control Center');screen('06-control-center')
    tap('Notifications',False,True);expect('Notifications');screen('07-notifications-permission')
    if int(shell('getprop','ro.build.version.sdk'))>=29:
        tap('Choose notification access',True,True);tap('Open Android settings',True)
        shell('cmd','notification','allow_listener',PACKAGE+'/.NotificationBridge')
        shell('input','keyevent','KEYCODE_BACK');time.sleep(1.5)
        shell('cmd','notification','post','-t','EaglePort verification','eagleport-verification','Local test notification')
        time.sleep(1.5);expect('EaglePort verification');screen('07b-live-notification')
        tap('Dismiss',False,True);time.sleep(1)
        assert find('EaglePort verification') is None,'Notification was not dismissed'
        results.append({'assertion':'live notification access and dismissal','result':'pass'})
        shell('cmd','notification','disallow_listener',PACKAGE+'/.NotificationBridge')
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.4)
    # Bottom-center goes Home. The actual nav bounds are queried because of insets.
    x1,y1,x2,y2=zone_bounds('Home')
    bottom_y=(y1+y2)//2
    swipe((x1+x2)//2,bottom_y,(x1+x2)//2,bottom_y-120)
    expect('Search your applications',True)
    swipe(240,420,240,250);expect('App Library');screen('08-app-library')
    tap('Search installed apps…');shell('input','text','Settings');time.sleep(.7);expect('Settings');screen('09-search-keyboard')
    tap_description('Settings');time.sleep(.8)
    activity=shell('dumpsys','activity','activities')
    assert any('com.android.settings/' in line for line in activity.splitlines() if 'ResumedActivity' in line or 'topResumedActivity' in line),'Installed Settings app did not open'
    history=json.loads(saved_preference('history') or '[]')
    assert any(entry.startswith('com.android.settings/') for entry in history),'Launch was not recorded in history: '+repr(history)
    results.append({'assertion':'real installed app launches and enters history','result':'pass'})
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.8)
    # Returning through Android Back is allowed to differ by system app/task behavior.
    start()
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.4)
    # Return Home through Android Home intent, then open recent-launch history.
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.7)
    x1,y1,x2,y2=zone_bounds('Recent Apps');swipe((x1+x2)//2,(y1+y2)//2,(x1+x2)//2,(y1+y2)//2-120)
    expect('Recent Apps');expect('Reopen application');screen('10-recents')
    # Bottom-left goes to the previous page.
    x1,y1,x2,y2=zone_bounds('Back')
    swipe((x1+x2)//2,(y1+y2)//2,(x1+x2)//2,(y1+y2)//2-120)
    expect('Search your applications',True)
    if int(shell('getprop','ro.build.version.sdk'))>=33:extra_customization()
    # Relaunch verifies onboarding persistence, without clearing app data.
    shell('am','force-stop',PACKAGE);start();assert find('Welcome to EaglePort OS') is None
    results.append({'assertion':'onboarding persists after restart','result':'pass'})
    before_xml=adb('shell','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml')
    preferences=ET.fromstring(before_xml)
    icon_setting=next(n.get('value') for n in preferences if n.get('name')=='home_icon')
    assert int(icon_setting)>=80,'Icon size edit was not saved'
    if Path('apk/app-debug.apk').exists():
        adb('install','-r','apk/app-debug.apk');start()
        after_xml=ET.fromstring(adb('shell','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml'))
        assert next(n.get('value') for n in after_xml if n.get('name')=='home_icon')==icon_setting
        assert next(n.get('value') for n in after_xml if n.get('name')=='onboarded')=='true'
        results.append({'assertion':'signed in-place reinstall preserves preferences','result':'pass'})
    shell('cmd','package','set-home-activity',PACKAGE+'/.MainActivity')
    shell('input','keyevent','KEYCODE_HOME');time.sleep(.7)
    assert PACKAGE in shell('cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.HOME')
    results.append({'assertion':'default launcher selection through Android','result':'pass'})
    # Reopenable onboarding and the remaining native pages, with real Back history.
    swipe(420,410,70,410);expect('Phone Status')
    tap('Launcher Settings',True,True)
    tap('Welcome & Gesture Guide',True,True);expect('Welcome to EaglePort OS')
    screen('11-reopened-welcome')
    tap('Return to Launcher Settings',True,True)
    expect('Welcome & Gesture Guide')
    results.append({'assertion':'settings guide reopens and returns to the same settings position','result':'pass'})
    tap('Watch-style lock preview',True,True);expect('Watch-style lock face')
    screen('12-lock-preview');shell('input','keyevent','KEYCODE_BACK');time.sleep(.4)
    tap('Recovery',True,True);expect('Recovery');screen('13-recovery')
    shell('input','keyevent','KEYCODE_BACK');time.sleep(.4)
    # Re-enter Home through the actual Android Home intent before size measurements.
    shell('am','start','-a','android.intent.action.MAIN','-c','android.intent.category.HOME','-n',PACKAGE+'/.MainActivity');time.sleep(.7)
    for width,height,density in [(480,960,200),(720,1280,280),(1080,2400,420)]:
        shell('wm','size',f'{width}x{height}');shell('wm','density',density);time.sleep(1);start();screen(f'home-{width}x{height}')
        (OUT/f'memory-{width}x{height}.txt').write_text(shell('dumpsys','meminfo',PACKAGE))
        (OUT/f'frames-{width}x{height}.txt').write_text(shell('dumpsys','gfxinfo',PACKAGE))
    logs=shell('logcat','-d','-s','AndroidRuntime:E','EaglePort:E')
    (OUT/'runtime-errors.txt').write_text(logs)
    assert 'FATAL EXCEPTION' not in logs,logs
    results.append({'assertion':'no fatal Android runtime exceptions','result':'pass'})

# Refuse before changing resolution, settings, app data, or taking screenshots.
assert shell('getprop','ro.kernel.qemu').strip()=='1' or shell('getprop','ro.boot.qemu').strip()=='1', 'This smoke driver only operates on an Android emulator'
try:main()
finally:
    screen('last-state')
    (OUT/'assertions.json').write_text(json.dumps(results,indent=2))
    (OUT/'logcat.txt').write_text(shell('logcat','-d','-t','1000'))
    (OUT/'preferences.xml').write_bytes(adb('exec-out','run-as',PACKAGE,'cat','shared_prefs/eagleport_settings.xml',check=False))
    shell('uiautomator','dump','/sdcard/eagleport-final.xml')
    (OUT/'last-ui.xml').write_bytes(adb('exec-out','cat','/sdcard/eagleport-final.xml'))
