package com.eagleport.launcher;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.*;
import android.text.format.DateUtils;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;

public final class MainActivity extends Activity {

  private static final int WALL_PICK = 100,
    HOME_ROLE = 101;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final ExecutorService networkWorker =
    Executors.newSingleThreadExecutor();
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final NavigationState navigation = new NavigationState();
  private final Map<String, Integer> scrollPositions = new HashMap<>();
  private Prefs prefs;
  private AppCatalog catalog;
  private WallpaperStore wallpaper;
  private PerformanceProfile profile;
  private Bitmap wallImage;
  private List<AppCatalog.Entry> entries = new ArrayList<>();
  private final Map<View, Integer> surfaces = new IdentityHashMap<>();
  private final Map<TextView, Integer> tones = new IdentityHashMap<>();
  private ImageView wallpaperView;
  private int legacyVisibleHeight;
  private int homeIconLimit = 112;
  private String settingsCategory = "",
    settingsFocus = "";
  private final Runnable clearLibrarySearch = this::clearLibrary;

  private void clearLibrary() {
    ui.removeCallbacks(clearLibrarySearch);
    libraryQuery = "";
    libraryPosition = 0;
    if (search != null && page.equals("library")) {
      search.setText("");
      if (libraryGrid != null) libraryGrid.setSelection(0);
    }
  }

  private View wallpaperPreview;
  private LinearLayout root, body, nav, notificationList;
  private FrameLayout sceneHost;
  private FrameLayout incomingClip;
  private View incomingPage;
  private String incomingDestination;
  private boolean settledGesture;
  private TextView profileInformation;
  private ScrollView pageScroll;
  private TextView clock, date, batteryText;
  private ProgressBar batteryBar;
  private EditText search;
  private GridView libraryGrid;
  private AppAdapter libraryAdapter;
  private String page = "home",
    libraryQuery = "";
  private int libraryPosition, base, accent, foreground, muted, homePage, homeVisibleCount;
  private boolean alive = true,
    resumed,
    scanning,
    loaded,
    editing,
    keyboardVisible,
    blocked,
    handledSwipe,
    verticalScrolling;
  private float startX, startY;
  private long downAt;
  private int navZone = -1;
  private String startPage;
  private int welcomeStep;
  private boolean firstWelcome;
  private final NotificationBridge.Observer notificationObserver = () ->
    ui.post(() -> {
      if (alive && resumed && page.equals("notifications")) fillNotifications();
    });
  private final BroadcastReceiver deviceReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context c, Intent i) {
      updateClock();
      updateBattery();
    }
  };
  private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context c, Intent i) {
      catalog.clear();
      loaded = false;
      scanApps();
    }
  };
  private final Runnable stable = () -> {
    if (alive) prefs.put("startup_pending", false);
  };

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    prefs = new Prefs(this);
    catalog = new AppCatalog(this);
    wallpaper = new WallpaperStore(this);
    getWindow().setSoftInputMode(
      WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    );
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(
      false
    );
    boolean interruptedStartup = prefs.bool("startup_pending", false);
    prefs.put("startup_pending", true);
    firstWelcome = !prefs.bool("onboarded", false);
    if (state != null) {
      String current = state.getString("page", "home");
      ArrayList<String> history = state.getStringArrayList("history");
      navigation.restore(
        current,
        history == null ? new ArrayList<>() : history
      );
      welcomeStep = state.getInt("welcome_step");
      libraryQuery = state.getString("query", "");
      libraryPosition = state.getInt("library_position");
      scrollPositions.put(current, state.getInt("page_scroll", 0));
    } else if (firstWelcome) navigation.go("welcome");
    else if (interruptedStartup) navigation.go("recovery");
    render(navigation.current());
    UpdateJob.schedule(this);
    automaticUpdates();
    ConnectivityManager updateConnectivity =
      (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
    updateNetwork = new ConnectivityManager.NetworkCallback() {
      @Override
      public void onAvailable(Network network) {
        ui.post(() -> {
          if (alive) automaticUpdates();
        });
      }
    };
    if (updateConnectivity != null) try {
      updateConnectivity.registerDefaultNetworkCallback(updateNetwork);
    } catch (RuntimeException ignored) {}
    worker.execute(() -> {
      Bitmap image = prefs.bool("custom_wall", false)
        ? wallpaper.load(profile.wallpaperEdge())
        : null;
      ui.post(() -> {
        if (!alive) return;
        wallImage = image;
        applyWall();
      });
    });
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    IntentFilter filter = new IntentFilter();
    filter.addAction(Intent.ACTION_TIME_TICK);
    filter.addAction(Intent.ACTION_TIME_CHANGED);
    filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
    filter.addAction(Intent.ACTION_BATTERY_CHANGED);
    registerReceiver(deviceReceiver, filter);
    IntentFilter packages = new IntentFilter();
    packages.addAction(Intent.ACTION_PACKAGE_ADDED);
    packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
    packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
    packages.addDataScheme("package");
    registerReceiver(packageReceiver, packages);
    NotificationBridge.observe(notificationObserver);
    updateClock();
    updateBattery();
    scanApps();
    if (page.equals("notifications")) fillNotifications();
    if (page.equals("control") || page.equals("health")) redraw();
    if (
      prefs.bool("feature_notifications", false) &&
      NotificationBridge.granted(this) &&
      !NotificationBridge.ready()
    ) NotificationBridge.requestRebind(
      new ComponentName(this, NotificationBridge.class)
    );
  }

  @Override
  protected void onPause() {
    endPreview();
    clearIncomingPage();
    stopMedia();
    if (page.equals("library")) clearLibrary();
    resumed = false;
    unregisterReceiver(deviceReceiver);
    unregisterReceiver(packageReceiver);
    NotificationBridge.unobserve(notificationObserver);
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    alive = false;
    ui.removeCallbacksAndMessages(null);
    if (updateNetwork != null) try {
      (
        (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)
      ).unregisterNetworkCallback(updateNetwork);
    } catch (RuntimeException ignored) {}
    catalog.close();
    worker.shutdownNow();
    networkWorker.shutdownNow();
    super.onDestroy();
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    go("home");
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    rememberPosition();
    out.putString("page", page);
    out.putStringArrayList("history", navigation.snapshot());
    out.putInt("welcome_step", welcomeStep);
    out.putString("query", libraryQuery);
    out.putInt("library_position", libraryPosition);
    out.putInt("page_scroll", pageScroll == null ? 0 : pageScroll.getScrollY());
    super.onSaveInstanceState(out);
  }

  @Override
  public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (catalog != null) catalog.clear();
    if (
      prefs != null &&
      level >= TRIM_MEMORY_RUNNING_LOW &&
      level < TRIM_MEMORY_UI_HIDDEN
    ) {
      PerformanceProfile.memoryPressure();
      profile = new PerformanceProfile(this, prefs);
      if (root != null) applyWall();
    }
  }

  private void scanApps() {
    if (scanning || !alive || loaded) return;
    scanning = true;
    worker.execute(() -> {
      List<AppCatalog.Entry> result;
      try {
        result = catalog.scan();
      } catch (RuntimeException e) {
        result = null;
      }
      List<AppCatalog.Entry> found = result;
      ui.post(() -> {
        scanning = false;
        if (!alive) return;
        if (found == null) {
          toast("Unable to read installed apps");
          return;
        }
        boolean changed = !signature(entries).equals(signature(found));
        entries = found;
        loaded = true;
        seed();
        if (changed && page.equals("library") && libraryAdapter != null) {
          int position =
            libraryGrid == null ? 0 : libraryGrid.getFirstVisiblePosition();
          filterApps(libraryQuery);
          if (position > 0 && libraryGrid != null) libraryGrid.setSelection(
            position
          );
        } else if (
          changed && (page.equals("home") || page.equals("edit"))
        ) redraw();
      });
    });
  }

  private String signature(List<AppCatalog.Entry> apps) {
    StringBuilder b = new StringBuilder();
    for (AppCatalog.Entry e : apps) b.append(e.id).append(e.label);
    return b.toString();
  }

  private void seed() {
    if (!prefs.has("home_apps")) {
      List<String> picked = new ArrayList<>();
      for (String name : new String[] {
        "gallery",
        "photos",
        "files",
        "play store",
        "browser",
        "music",
        "phone",
      })
        for (AppCatalog.Entry e : entries)
          if (e.label.equalsIgnoreCase(name) && !picked.contains(e.id)) {
            picked.add(e.id);
            break;
          }
      for (AppCatalog.Entry e : entries) {
        if (picked.size() >= 6) break;
        if (!picked.contains(e.id)) picked.add(e.id);
      }
      prefs.list("home_apps", picked);
    }
    if (!prefs.has("dock_apps")) {
      List<String> picked = new ArrayList<>();
      for (String name : new String[] {
        "phone",
        "messages",
        "camera",
        "chrome",
      })
        for (AppCatalog.Entry e : entries)
          if (e.label.equalsIgnoreCase(name) && !picked.contains(e.id)) {
            picked.add(e.id);
            break;
          }
      for (AppCatalog.Entry e : entries) {
        if (picked.size() >= 4) break;
        if (!picked.contains(e.id)) picked.add(e.id);
      }
      prefs.list("dock_apps", picked);
    }
  }

  private AppCatalog.Entry entry(String id) {
    for (AppCatalog.Entry e : entries) if (e.id.equals(id)) return e;
    return null;
  }

  private int dp(float value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private float widthDp() {
    return getResources().getConfiguration().screenWidthDp;
  }

  private void colors() {
    switch (prefs.str("theme", "ocean")) {
      case "emerald":
        base = 0xff032621;
        accent = 0xff37e6b0;
        break;
      case "violet":
        base = 0xff160e36;
        accent = 0xffbd96ff;
        break;
      case "sunset":
        base = 0xff341326;
        accent = 0xffffb075;
        break;
      case "midnight":
        base = 0xff080f1c;
        accent = 0xff9eb8d5;
        break;
      default:
        base = 0xff03274b;
        accent = 0xff00dcff;
    }
    if (prefs.num("accent", 0) != 0) accent = prefs.num("accent", 0);
    foreground = prefs.bool("light", false) ? 0xff062642 : Color.WHITE;
    muted = prefs.bool("light", false) ? 0xff31536c : 0xffc1dfed;
    if (prefs.bool("light", false)) {
      base = Glass.blend(base, Color.WHITE, .85f);
      while (Color.luminance(accent) > .15f)
        accent = Glass.blend(accent, Color.BLACK, .2f);
    }
    profile = new PerformanceProfile(this, prefs);
    catalog.resize(profile.cacheKb());
  }

  private LinearLayout vertical() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  private LinearLayout horizontal() {
    LinearLayout v = new LinearLayout(this);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  private LinearLayout.LayoutParams lp(int w, int h) {
    return new LinearLayout.LayoutParams(w, h);
  }

  private TextView text(String value, float size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setFontFeatureSettings("tnum");
    if (page.equals("settings") || page.equals("welcome")) tones.put(
      t,
      color == foreground ? 0 : color == muted ? 1 : color == accent ? 2 : 3
    );
    return t;
  }

  private TextView title(String value, float size) {
    TextView t = text(value, size, foreground);
    t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return t;
  }

  private TextView accentText(String value, float size) {
    TextView t = text(value, size, accent);
    if (tones.containsKey(t)) tones.put(t, 2);
    return t;
  }

  private void add(LinearLayout parent, View view, int height) {
    parent.addView(view, lp(-1, height));
  }

  private void space(LinearLayout parent, int height) {
    add(parent, new View(this), dp(height));
  }

  private void gap(LinearLayout parent, int width) {
    parent.addView(new View(this), lp(dp(width), 1));
  }

  private Drawable panel(int radius) {
    return Glass.panel(
      base,
      accent,
      dp(radius),
      profile.lite ? 96 : prefs.num("glass_alpha", 72),
      prefs.bool("feature_glow", true) ? prefs.num("glass_border", 62) : 15,
      profile.glassQuality() == 2 && prefs.bool("feature_reflections", true),
      profile.gradientQuality()
    );
  }

  private void decorate(View view, int radius) {
    if (page.equals("settings") || page.equals("welcome")) surfaces.put(
      view,
      radius
    );
    view.setBackground(panel(radius));
    view.setElevation(dp(profile.shadowDp()));
  }

  private TextView button(String label, Runnable action) {
    TextView t = text(label, 14, foreground);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(12), dp(10), dp(12), dp(10));
    t.setMinHeight(dp(48));
    decorate(t, 18);
    t.setFocusable(true);
    t.setOnClickListener(v -> action.run());
    return t;
  }

  private ImageView iconButton(int icon, String label, Runnable action) {
    ImageView view = new ImageView(this);
    view.setImageResource(icon);
    view.setTag("foreground_icon");
    view.setImageTintList(ColorStateList.valueOf(foreground));
    view.setPadding(dp(12), dp(12), dp(12), dp(12));
    decorate(view, 16);
    view.setContentDescription(label);
    view.setFocusable(true);
    view.setOnClickListener(v -> action.run());
    return view;
  }

  private TextView primary(String label, Runnable action) {
    TextView t = button(label, action);
    t.setTextColor(Color.WHITE);
    t.setTypeface(null, Typeface.BOLD);
    t.setBackground(Glass.panel(0xff0464a2, accent, dp(20), 100, 90, true));
    if (tones.containsKey(t)) tones.put(t, 3);
    if (surfaces.containsKey(t)) surfaces.put(t, -20);
    return t;
  }

  private LinearLayout card(LinearLayout parent) {
    LinearLayout c = vertical();
    c.setPadding(dp(14), dp(12), dp(14), dp(12));
    decorate(c, 22);
    add(parent, c, -2);
    space(parent, 10);
    return c;
  }

  private void section(LinearLayout parent, String label) {
    space(parent, 10);
    TextView t = accentText(label.toUpperCase(Locale.ROOT), 11);
    t.setLetterSpacing(.13f);
    add(parent, t, -2);
    space(parent, 8);
  }

  private void heading(LinearLayout parent, String kicker, String label) {
    add(parent, accentText(kicker, 10), -2);
    space(parent, 2);
    add(parent, title(label, 26), -2);
    space(parent, 14);
  }

  private void action(
    LinearLayout parent,
    String name,
    String description,
    Runnable run
  ) {
    LinearLayout c = card(parent);
    LinearLayout row = horizontal();
    LinearLayout labels = vertical();
    add(labels, title(name, 16), -2);
    if (!description.isEmpty()) {
      TextView sub = text(description, 12, muted);
      sub.setPadding(0, dp(4), 0, 0);
      add(labels, sub, -2);
    }
    row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    gap(row, 10);
    row.addView(accentText("›", 24), lp(dp(18), dp(40)));
    add(c, row, -2);
    c.setMinimumHeight(dp(56));
    c.setFocusable(true);
    c.setContentDescription(name + ". " + description);
    c.setOnClickListener(v -> run.run());
  }

  private LinearLayout scroll() {
    pageScroll = new ScrollView(this);
    pageScroll.setVerticalScrollBarEnabled(false);
    pageScroll.setClipToPadding(false);
    body.addView(pageScroll, lp(-1, -1));
    LinearLayout content = vertical();
    content.setPadding(dp(18), dp(8), dp(18), dp(14));
    pageScroll.addView(content, new ScrollView.LayoutParams(-1, -2));
    return content;
  }

  private void brand(LinearLayout parent, boolean home) {
    // Navigation lives in gestures and categorized settings, never repeated header buttons.
  }

  private void applyWall() {
    if (wallpaperView != null) {
      wallpaperView.setImageDrawable(
        new Glass.Wall(
          base,
          accent,
          prefs.bool("custom_wall", false) ? wallImage : null,
          prefs.bool("wall_fit", false),
          prefs.bool("wall_tint", false) ? 50 : 0,
          prefs.num("wall_opacity", 100),
          profile.feature("background")
        )
      );
      if (Build.VERSION.SDK_INT >= 31) wallpaperView.setRenderEffect(
        profile.feature("blur") &&
          !prefs.str("blur_quality", "medium").equals("off")
          ? RenderEffect.createBlurEffect(
              dp(
                prefs.str("blur_quality", "medium").equals("low")
                  ? 3
                  : prefs.str("blur_quality", "medium").equals("high")
                    ? 12
                    : 7
              ),
              dp(
                prefs.str("blur_quality", "medium").equals("low")
                  ? 3
                  : prefs.str("blur_quality", "medium").equals("high")
                    ? 12
                    : 7
              ),
              Shader.TileMode.CLAMP
            )
          : null
      );
    }
  }

  private boolean animations() {
    return (
      !prefs.str("animation_quality", "standard").equals("off") &&
      profile.feature("animations") &&
      Settings.Global.getFloat(
        getContentResolver(),
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
      ) > 0
    );
  }

  private boolean gestureAnimations(String action) {
    String destination =
      action == null ? incomingDestination : gestureDestination(action);
    return (
      animations() &&
      !prefs.str("gesture_quality", "standard").equals("off") &&
      (!(page.equals("recents") || "recents".equals(destination)) ||
        profile.feature("recent_animations"))
    );
  }

  private void rememberPosition() {
    if (pageScroll != null) scrollPositions.put(page, pageScroll.getScrollY());
    if (search != null) libraryQuery = search.getText().toString();
    if (libraryGrid != null) libraryPosition =
      libraryGrid.getFirstVisiblePosition();
  }

  private void go(String next) {
    if (next.equals("back")) {
      onBackPressed();
      return;
    }
    rememberPosition();
    if (!next.equals(page)) {
      scrollPositions.remove(next);
      libraryPosition = 0;
    }
    if (page.equals("library") && !next.equals("library")) {
      ui.removeCallbacks(clearLibrarySearch);
      libraryQuery = "";
      libraryPosition = 0;
    }
    if (!navigation.go(next) && !next.equals("home")) {
      settledGesture = false;
      return;
    }
    render(next);
  }

  private void redraw() {
    rememberPosition();
    render(page);
  }

  private void render(String next) {
    if (!alive) return;
    gestureDebug("render begin " + next);
    clearIncomingPage();
    if (getCurrentFocus() instanceof EditText) {
      InputMethodManager ime = (InputMethodManager) getSystemService(
        INPUT_METHOD_SERVICE
      );
      ime.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
    }
    stopMedia();
    page = next;
    search = null;
    libraryGrid = null;
    pageScroll = null;
    clock = null;
    date = null;
    batteryText = null;
    batteryBar = null;
    notificationList = null;
    wallpaperPreview = null;
    profileInformation = null;
    keyboardVisible = false;
    try {
      surfaces.clear();
      tones.clear();
      colors();
      root = vertical();
      root.setFocusableInTouchMode(true);
      body = vertical();
      FrameLayout viewport = new FrameLayout(this);
      viewport.addView(body, new FrameLayout.LayoutParams(-1, -1));
      root.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
      FrameLayout scene = new FrameLayout(this);
      sceneHost = scene;
      wallpaperView = new ImageView(this);
      wallpaperView.setScaleType(ImageView.ScaleType.FIT_XY);
      scene.addView(wallpaperView, new FrameLayout.LayoutParams(-1, -1));
      scene.addView(root, new FrameLayout.LayoutParams(-1, -1));
      applyWall();
      switch (page) {
        case "library":
          library();
          break;
        case "settings":
          settingsPage();
          break;
        case "health":
          health();
          break;
        case "control":
          control();
          break;
        case "notifications":
          notifications();
          break;
        case "recents":
          recents();
          break;
        case "edit":
          editHome();
          break;
        case "welcome":
          welcome();
          break;
        case "recovery":
          recovery();
          break;
        case "lock":
          lockPreview();
          break;
        default:
          if (page.startsWith("settings:")) settingsPage();
          else home();
      }
      bottom();
      retintControls(root);
      setContentView(scene);
      applyInsets();
      updateClock();
      updateBattery();
      if (pageScroll != null) {
        ScrollView target = pageScroll;
        int y = scrollPositions.getOrDefault(page, 0);
        target.post(() -> target.scrollTo(0, y));
      }
      if (
        !settledGesture &&
        animations() &&
        (!page.equals("recents") || profile.feature("recent_animations"))
      ) {
        body.setAlpha(.25f);
        body.setTranslationY(dp(9));
        body
          .animate()
          .alpha(1)
          .translationY(0)
          .setDuration(
            prefs.str("animation_quality", "standard").equals("reduced")
              ? Math.min(120, prefs.num("transition_speed", 220))
              : prefs.str("animation_quality", "standard").equals("enhanced")
                ? Math.min(450, prefs.num("transition_speed", 220) + 100)
                : prefs.num("transition_speed", 220)
          )
          .start();
      }
      settledGesture = false;
      ui.removeCallbacks(stable);
      ui.postDelayed(stable, 1200);
      gestureDebug(
        "render end " +
          page +
          " root=" +
          System.identityHashCode(root) +
          " nav=" +
          System.identityHashCode(nav)
      );
    } catch (RuntimeException e) {
      android.util.Log.e("EaglePort", "Render failed", e);
      fallback();
    }
  }

  private void fallback() {
    page = "recovery";
    prefs.safeMode();
    LinearLayout v = vertical();
    v.setPadding(dp(24), dp(40), dp(24), dp(24));
    v.setBackgroundColor(0xff03274b);
    add(v, text("EaglePort recovery", 25, Color.WHITE), -2);
    add(
      v,
      text(
        "A screen could not load. Your shortcuts and photo are preserved.",
        16,
        Color.WHITE
      ),
      -2
    );
    add(v, button("Try safe Home", () -> go("home")), -2);
    add(v, button("Choose Android Home", this::chooseHome), -2);
    setContentView(v);
    prefs.put("startup_pending", false);
  }

  private void bottom() {
    nav = horizontal();
    nav.setPadding(dp(12), 0, dp(12), 0);
    for (int i = 0; i < 3; i++) {
      final int zone = i;
      FrameLayout cell = new FrameLayout(this);
      cell.setContentDescription(
        new String[] { "Back", "Home", "Recent Apps" }[i]
      );
      cell.setFocusable(true);
      cell.setOnClickListener(v -> navAction(zone));
      if (prefs.bool("gesture", true)) {
        if (i == 1) {
          View line = new View(this);
          GradientDrawable bg = new GradientDrawable();
          bg.setColor(foreground);
          bg.setCornerRadius(dp(5));
          line.setBackground(bg);
          cell.addView(
            line,
            new FrameLayout.LayoutParams(
              dp(
                Math.min(
                  prefs.num("indicator_size", 88),
                  Math.max(48, (widthDp() - 24) / 3 - 8)
                )
              ),
              dp(5),
              Gravity.CENTER
            )
          );
        }
      } else {
        TextView label = text(
          new String[] { "‹", "⌂", "▢" }[i],
          24,
          foreground
        );
        label.setGravity(Gravity.CENTER);
        cell.addView(label, new FrameLayout.LayoutParams(-1, -1));
      }
      nav.addView(cell, new LinearLayout.LayoutParams(0, dp(48), 1));
    }
    add(root, nav, dp(48));
  }

  private void applyInsets() {
    final LinearLayout insetRoot = root,
      insetNav = nav;
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setStatusBarColor(Color.TRANSPARENT);
      getWindow().setNavigationBarColor(Color.TRANSPARENT);
      WindowInsetsController controller = getWindow().getInsetsController();
      if (controller != null) {
        if (prefs.bool("gesture", true)) {
          controller.hide(WindowInsets.Type.navigationBars());
          controller.setSystemBarsBehavior(
            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
          );
        } else controller.show(WindowInsets.Type.navigationBars());
        int lightBars =
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
          WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(
          prefs.bool("light", false) ? lightBars : 0,
          lightBars
        );
      }
      insetRoot.setOnApplyWindowInsetsListener((v, insets) -> {
        if (root != insetRoot || nav != insetNav) return insets;
        android.graphics.Insets bars = insets.getInsetsIgnoringVisibility(
          WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
        );
        android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
        android.graphics.Insets gestures = insets.getInsetsIgnoringVisibility(
          WindowInsets.Type.systemGestures() |
            WindowInsets.Type.mandatorySystemGestures()
        );
        keyboardVisible = insets.isVisible(WindowInsets.Type.ime());
        insetRoot.setPadding(
          bars.left,
          bars.top,
          bars.right,
          Math.max(Math.max(bars.bottom, gestures.bottom), ime.bottom)
        );
        insetNav.setVisibility(keyboardVisible ? View.GONE : View.VISIBLE);
        return insets;
      });
      insetRoot.requestApplyInsets();
    } else {
      root.setFitsSystemWindows(true);
      getWindow().setStatusBarColor(base);
      getWindow().setNavigationBarColor(base);
      int flags = prefs.bool("light", false)
        ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
          View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        : 0;
      if (prefs.bool("gesture", true)) flags |=
        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
      getWindow().getDecorView().setSystemUiVisibility(flags);
      if (root.getTag() == null) {
        root.setTag("legacy_insets");
        legacyVisibleHeight = 0;
        insetRoot.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
          if (root != insetRoot || nav != insetNav) return;
          Rect frame = new Rect();
          insetRoot.getWindowVisibleDisplayFrame(frame);
          boolean editingInput = getCurrentFocus() instanceof EditText;
          if (!editingInput) legacyVisibleHeight = Math.max(
            legacyVisibleHeight,
            frame.height()
          );
          keyboardVisible =
            editingInput && legacyVisibleHeight - frame.height() > dp(150);
          insetNav.setVisibility(keyboardVisible ? View.GONE : View.VISIBLE);
        });
      }
    }
  }

  private void navAction(int zone) {
    if (zone == 0) onBackPressed();
    else go(zone == 1 ? "home" : "recents");
  }

  @Override
  public void onBackPressed() {
    if (keyboardVisible) {
      (
        (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)
      ).hideSoftInputFromWindow(root.getWindowToken(), 0);
      root.requestFocus();
      return;
    }
    if (page.equals("home")) return;
    rememberPosition();
    if (page.equals("library")) clearLibrary();
    render(navigation.back());
  }

  private boolean interactiveAt(View v, float x, float y) {
    if (v.getVisibility() != View.VISIBLE) return false;
    int[] location = new int[2];
    v.getLocationOnScreen(location);
    if (
      x < location[0] ||
      y < location[1] ||
      x > location[0] + v.getWidth() ||
      y > location[1] + v.getHeight()
    ) return false;
    if (v instanceof ScrollView && v.canScrollVertically(1)) verticalScrolling =
      true;
    if (
      v instanceof SeekBar ||
      v instanceof EditText ||
      v instanceof CompoundButton ||
      v instanceof HorizontalScrollView
    ) return true;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = g.getChildCount() - 1; i >= 0; i--) if (
        interactiveAt(g.getChildAt(i), x, y)
      ) return true;
    }
    return false;
  }

  private void clearIncomingPage() {
    if (body != null) {
      body.animate().withEndAction(null).cancel();
      body.setTranslationX(0);
      body.setTranslationY(0);
      body.setAlpha(1);
    }
    if (incomingClip != null) {
      incomingClip.animate().cancel();
      untrack(incomingClip);
      if (incomingClip.getParent() instanceof ViewGroup) (
        (ViewGroup) incomingClip.getParent()
      ).removeView(incomingClip);
    }
    incomingClip = null;
    incomingPage = null;
    incomingDestination = null;
  }

  private String gestureDestination(String action) {
    if (!action.equals("back")) return action;
    ArrayList<String> history = navigation.snapshot();
    return history.isEmpty() ? "home" : history.get(history.size() - 1);
  }

  private void followGesture(String action, float dx, float dy) {
    if (!gestureAnimations(action)) return;
    String destination = gestureDestination(action);
    if (destination.equals(page)) return;
    if (!destination.equals(page) && !destination.equals(incomingDestination)) {
      clearIncomingPage();
      incomingDestination = destination;
      if (!prefs.str("gesture_quality", "standard").equals("reduced")) {
        incomingPage = buildPageContent(destination);
        incomingClip = new FrameLayout(this);
        incomingClip.setClipChildren(true);
        incomingClip.addView(
          incomingPage,
          new FrameLayout.LayoutParams(-1, -1)
        );
        int[] pos = new int[2],
          scenePos = new int[2];
        body.getLocationOnScreen(pos);
        sceneHost.getLocationOnScreen(scenePos);
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(
          body.getWidth(),
          body.getHeight()
        );
        bounds.leftMargin = pos[0] - scenePos[0];
        bounds.topMargin = pos[1] - scenePos[1];
        sceneHost.addView(incomingClip, 1, bounds);
      }
    }
    boolean horizontal = Math.abs(dx) > Math.abs(dy);
    float distance = horizontal ? dp(dx) : dp(dy),
      size = horizontal ? body.getWidth() : body.getHeight();
    distance = Math.max(-size, Math.min(size, distance));
    body.setTranslationX(horizontal ? distance : 0);
    body.setTranslationY(horizontal ? 0 : distance);
    if (incomingPage != null) {
      float offset = (distance > 0 ? -size : size) + distance;
      incomingPage.setTranslationX(horizontal ? offset : 0);
      incomingPage.setTranslationY(horizontal ? 0 : offset);
    }
  }

  private void settleGesture(String action) {
    final LinearLayout source = body;
    final View destinationView = incomingPage;
    if (action != null && gestureDestination(action).equals(page)) {
      clearIncomingPage();
      return;
    }
    if (action == null) {
      if (gestureAnimations(null)) {
        body
          .animate()
          .translationX(0)
          .translationY(0)
          .alpha(1)
          .setDuration(140)
          .withEndAction(() -> {
            if (body == source) clearIncomingPage();
          })
          .start();
      } else clearIncomingPage();
      return;
    }
    if (!gestureAnimations(action)) {
      clearIncomingPage();
      settledGesture = true;
      go(action);
      return;
    }
    boolean horizontal =
      Math.abs(body.getTranslationX()) > Math.abs(body.getTranslationY());
    float direction = horizontal
      ? body.getTranslationX()
      : body.getTranslationY();
    float edge =
      (direction >= 0 ? 1 : -1) *
      (horizontal ? body.getWidth() : body.getHeight());
    int duration = prefs.str("gesture_quality", "standard").equals("reduced")
      ? 80
      : Math.max(100, Math.min(450, prefs.num("transition_speed", 220)));
    if (incomingPage != null) incomingPage
      .animate()
      .translationX(0)
      .translationY(0)
      .setDuration(duration)
      .start();
    body
      .animate()
      .translationX(horizontal ? edge : 0)
      .translationY(horizontal ? 0 : edge)
      .setDuration(duration)
      .withEndAction(() -> {
        if (body != source || incomingPage != destinationView) return;
        clearIncomingPage();
        settledGesture = true;
        go(action);
      })
      .start();
  }

  private String pendingGesture;
  private VelocityTracker velocity;

  private void gestureDebug(String message) {
    if (
      (getApplicationInfo().flags &
        android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) !=
      0
    ) android.util.Log.d("EaglePortGesture", message);
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    if (root == null) return super.dispatchTouchEvent(event);
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      if (incomingDestination != null) clearIncomingPage();
      gestureDebug(
        "touch root=" +
          System.identityHashCode(root) +
          " nav=" +
          System.identityHashCode(nav) +
          " rootSize=" +
          root.getWidth() +
          "," +
          root.getHeight() +
          " attached=" +
          root.isAttachedToWindow()
      );
      if (velocity != null) velocity.recycle();
      velocity = VelocityTracker.obtain();
      startX = event.getRawX();
      startY = event.getRawY();
      startPage = page;
      downAt = SystemClock.uptimeMillis();
      handledSwipe = false;
      pendingGesture = null;
      navZone = -1;
      verticalScrolling = false;
      blocked = keyboardVisible || interactiveAt(root, startX, startY);
      int[] top = new int[2];
      body.getLocationOnScreen(top);
      if (startY < top[1] + dp(36)) navZone = 3;
      if (nav != null && nav.isShown() && prefs.bool("gesture", true)) {
        int[] xy = new int[2];
        nav.getLocationOnScreen(xy);
        if (startY >= xy[1] && startY < xy[1] + nav.getHeight()) navZone =
          Math.max(
            0,
            Math.min(
              2,
              (int) (((startX - xy[0]) * 3) / Math.max(1, nav.getWidth()))
            )
          );
        if (
          (getApplicationInfo().flags &
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) !=
          0
        ) android.util.Log.d(
          "EaglePortGesture",
          "page=" +
            page +
            " down=" +
            startX +
            "," +
            startY +
            " nav=" +
            xy[0] +
            "," +
            xy[1] +
            "," +
            nav.getWidth() +
            "," +
            nav.getHeight() +
            " zone=" +
            navZone
        );
      }
    }
    if (velocity != null) velocity.addMovement(event);
    if (event.getPointerCount() > 1) {
      blocked = true;
      pendingGesture = null;
      clearIncomingPage();
      body
        .animate()
        .translationX(0)
        .translationY(0)
        .alpha(1)
        .setDuration(120)
        .start();
    }
    float dx =
        (event.getRawX() - startX) / getResources().getDisplayMetrics().density,
      dy =
        (event.getRawY() - startY) / getResources().getDisplayMetrics().density;
    if (action == MotionEvent.ACTION_MOVE && Objects.equals(startPage, page)) {
      String candidate = GestureRouter.resolve(
        page,
        dx,
        dy,
        navZone,
        blocked,
        SystemClock.uptimeMillis() - downAt,
        12,
        verticalScrolling
      );
      if (candidate != null) {
        if (pendingGesture == null) {
          MotionEvent cancel = MotionEvent.obtain(event);
          cancel.setAction(MotionEvent.ACTION_CANCEL);
          super.dispatchTouchEvent(cancel);
          cancel.recycle();
        }
        pendingGesture = candidate;
        followGesture(candidate, dx, dy);
        return true;
      }
    }
    if (
      action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
    ) {
      boolean had = pendingGesture != null;
      float threshold = prefs.num("gesture_threshold", 54);
      if (velocity != null && action == MotionEvent.ACTION_UP) {
        velocity.computeCurrentVelocity(1000);
        float density = getResources().getDisplayMetrics().density;
        float speed =
          Math.max(
            Math.abs(velocity.getXVelocity()),
            Math.abs(velocity.getYVelocity())
          ) / density;
        if (
          speed >
          (ViewConfiguration.get(this).getScaledMinimumFlingVelocity() /
            density) *
            4
        ) threshold = Math.max(
          ViewConfiguration.get(this).getScaledTouchSlop() / density,
          Math.min(threshold, 24)
        );
      }
      String next =
        action == MotionEvent.ACTION_UP
          ? GestureRouter.resolve(
              page,
              dx,
              dy,
              navZone,
              blocked,
              SystemClock.uptimeMillis() - downAt,
              threshold,
              verticalScrolling
            )
          : null;
      if (velocity != null) {
        velocity.recycle();
        velocity = null;
      }
      pendingGesture = null;
      if (had) {
        if (next != null) followGesture(next, dx, dy);
        settleGesture(next);
        return true;
      }
    }
    return super.dispatchTouchEvent(event);
  }

  private void updateClock() {
    Date now = new Date();
    if (clock != null) clock.setText(
      android.text.format.DateFormat.getTimeFormat(this).format(now)
    );
    if (date != null) date.setText(
      DateFormat.getDateInstance(DateFormat.FULL).format(now)
    );
  }

  private Intent battery() {
    return registerReceiver(
      null,
      new IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    );
  }

  private int batteryPercent(Intent b) {
    if (b == null) return -1;
    int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 0),
      level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
    return scale > 0 && level >= 0 ? (level * 100) / scale : -1;
  }

  private boolean charging(Intent b) {
    if (b == null) return false;
    int s = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
    return (
      s == BatteryManager.BATTERY_STATUS_CHARGING ||
      s == BatteryManager.BATTERY_STATUS_FULL
    );
  }

  private void updateBattery() {
    Intent b = battery();
    int p = batteryPercent(b);
    if (batteryText != null) batteryText.setText(
      p < 0
        ? "Battery unavailable"
        : p + "%  ·  " + (charging(b) ? "Charging" : "Battery")
    );
    if (batteryBar != null) batteryBar.setProgress(Math.max(0, p));
  }

  private ProgressBar meter(int percent, int color) {
    ProgressBar bar = new ProgressBar(
      this,
      null,
      android.R.attr.progressBarStyleHorizontal
    );
    bar.setProgressTintList(ColorStateList.valueOf(color));
    bar.setProgressBackgroundTintList(
      ColorStateList.valueOf(Glass.alpha(accent, 40))
    );
    bar.setMax(100);
    bar.setProgress(Math.max(0, Math.min(100, percent)));
    return bar;
  }

  private boolean weatherLoading;

  private void refreshWeather(TextView label) {
    String coords = prefs.str("weather_coordinates", "");
    if (coords.isEmpty() || weatherLoading) return;
    long checked = 0;
    try {
      checked = Long.parseLong(prefs.str("weather_checked", "0"));
    } catch (NumberFormatException ignored) {}
    if (
      System.currentTimeMillis() - checked <
      Math.max(profile.lite ? 120 : 15, prefs.num("weather_refresh", 60)) *
        60 *
        1000L
    ) return;
    weatherLoading = true;
    prefs.put("weather_checked", Long.toString(System.currentTimeMillis()));
    networkWorker.execute(() -> {
      try {
        String[] parts = coords.split(",");
        double lat = Double.parseDouble(parts[0]),
          lon = Double.parseDouble(parts[1]);
        String url =
          "https://api.open-meteo.com/v1/forecast?latitude=" +
          lat +
          "&longitude=" +
          lon +
          "&current=temperature_2m,weather_code";
        org.json.JSONObject result = new org.json.JSONObject(
          new String(
            UpdateRepository.request(url, 262144),
            java.nio.charset.StandardCharsets.UTF_8
          )
        ).getJSONObject("current");
        String value =
          result.getDouble("temperature_2m") +
          "°C · updated " +
          result.optString("time") +
          " · Open-Meteo";
        prefs.put("weather_reading", value);
        ui.post(() -> {
          if (alive && label.isAttachedToWindow()) label.setText(value);
        });
      } catch (Exception ignored) {
      } finally {
        weatherLoading = false;
      }
    });
  }

  private void home() {
    HomeLayout content = new HomeLayout(this);
    content.setPadding(dp(18), dp(6), dp(18), 0);
    body.addView(content, lp(-1, -1));
    boolean tiny = getResources().getConfiguration().screenHeightDp < 500;
    if (profile.feature("widgets") && prefs.bool("widget_clock", true)) {
      LinearLayout time = card(content);
      content.optionalWidget(time);
      time.setGravity(Gravity.CENTER);
      clock = text("", tiny ? 30 : Math.min(56, widthDp() * .15f), foreground);
      clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
      clock.setGravity(Gravity.CENTER);
      add(time, clock, -2);
      date = text("", 11, muted);
      date.setGravity(Gravity.CENTER);
      add(time, date, -2);
    }
    if (profile.feature("widgets") && prefs.bool("widget_battery", true)) {
      LinearLayout battery = card(content);
      content.optionalWidget(battery);
      LinearLayout line = horizontal();
      line.addView(text("ϟ", 24, 0xff09f1af), lp(dp(30), dp(30)));
      batteryText = title("", tiny ? 14 : 18);
      line.addView(batteryText, new LinearLayout.LayoutParams(0, -2, 1));
      add(battery, line, -2);
      batteryBar = meter(0, 0xff00edb2);
      add(battery, batteryBar, dp(6));
      battery.setOnClickListener(v -> go("health"));
      battery.setContentDescription("Battery. Open Phone Status");
    }
    if (profile.feature("widgets") && prefs.bool("widget_weather", false)) {
      TextView weather = text(
        prefs.str(
          "weather_reading",
          "Weather unavailable · choose coordinates in Home Screen settings"
        ),
        12,
        foreground
      );
      decorate(weather, 18);
      weather.setPadding(dp(12), dp(6), dp(12), dp(6));
      add(content, weather, dp(42));
      content.optionalWidget(weather);
      refreshWeather(weather);
    }
    List<AppCatalog.Entry> selected = new ArrayList<>();
    for (String id : prefs.list("home_apps")) {
      AppCatalog.Entry e = entry(id);
      if (e != null && selected.size() < 9) selected.add(e);
    }
    homeVisibleCount = selected.size();
    LauncherGrid grid = new LauncherGrid(
      this,
      prefs.str("home_layout", "grid").equals("honey"),
      iconDp("home", selected.size()),
      prefs.num("label_size", 12),
      dp(prefs.num("icon_spacing", 8))
    );
    for (AppCatalog.Entry e : selected) grid.addView(appIcon(e, "home", false));
    content.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    content.applicationGrid(grid, selected.size());
    grid.setContentDescription("Home application grid");
    grid.setOnLongClickListener(v -> {
      editing = false;
      go("edit");
      return true;
    });
    LinearLayout dock = horizontal();
    dock.setContentDescription("Application dock");
    dock.setPadding(dp(4), dp(tiny ? 3 : 6), dp(4), dp(tiny ? 3 : 6));
    decorate(dock, 24);
    for (String id : prefs.list("dock_apps")) {
      AppCatalog.Entry e = entry(id);
      if (e != null) dock.addView(
        appIcon(e, "dock", false),
        new LinearLayout.LayoutParams(0, -2, 1)
      );
    }
    if (dock.getChildCount() == 0) dock.addView(
      button("Customize dock", () -> {
        editing = true;
        go("edit");
      }),
      lp(-1, dp(48))
    );
    add(content, dock, -2);
  }

  private int iconDp(String where, int count) {
    int global = prefs.num("icon_size", 100);
    int size = prefs.num(
      where + "_icon",
      where.equals("dock") ? 45 : where.equals("home") ? 64 : 58
    );
    if (
      where.equals("home") &&
      prefs.bool("adaptive_layout", true) &&
      count > 0 &&
      count <= 3
    ) size = Math.max(size, 78);
    return Math.max(28, Math.min(112, (size * global) / 100));
  }

  private View appIcon(AppCatalog.Entry entry, String where, boolean honey) {
    int size = iconDp(where, where.equals("home") ? homeVisibleCount : 0);
    int columns = where.equals("dock")
      ? Math.max(1, prefs.list("dock_apps").size())
      : columns(where, entries.size());
    int maxWidth = (int) ((widthDp() - 46) / Math.max(1, columns) - 12);
    size = Math.min(size, Math.max(28, maxWidth));
    LinearLayout cell = vertical();
    cell.setGravity(Gravity.CENTER);
    cell.setPadding(dp(3), dp(5), dp(3), dp(5));
    cell.setMinimumHeight(dp(48));
    cell.setContentDescription(entry.label);
    ImageView image = new ImageView(this);
    catalog.bind(image, entry);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setPadding(dp(7), dp(7), dp(7), dp(7));
    decorate(image, size / 4);
    if (!prefs.bool("feature_icon_effects", true)) {
      surfaces.remove(image);
      image.setBackground(
        Glass.panel(base, accent, dp(size / 4), 96, 15, false)
      );
    }
    if (honey) image.setClipToOutline(true);
    cell.addView(image, lp(dp(size), dp(size)));
    float visibleLabel = prefs.num("label_size", 12);
    if (
      where.equals("dock") &&
      getResources().getConfiguration().fontScale > 1.3f &&
      getResources().getConfiguration().screenHeightDp < 600
    ) visibleLabel = Math.min(visibleLabel, 12);
    TextView label = text(entry.label, visibleLabel, foreground);
    label.setGravity(Gravity.CENTER);
    label.setMaxLines(where.equals("dock") ? 1 : 2);
    label.setEllipsize(TextUtils.TruncateAt.END);
    label.setPadding(0, dp(3), 0, 0);
    label.setMinHeight(dp(Math.max(20, prefs.num("label_size", 12) * 1.5f)));
    add(cell, label, -2);
    cell.setFocusable(true);
    cell.setOnClickListener(v -> launch(entry));
    cell.setOnLongClickListener(v -> {
      blocked = true;
      appMenu(entry);
      return true;
    });
    return cell;
  }

  private int columns(String where, int count) {
    if (!prefs.bool("adaptive_layout", true)) return Math.max(
      2,
      Math.min(
        (int) ((widthDp() - 36) / 56),
        Math.min(8, prefs.num("columns", 3))
      )
    );
    int size = iconDp(where, 0);
    int columns = Math.max(
      2,
      Math.min(8, (int) ((widthDp() - 36) / (size + 26)))
    );
    if (where.equals("home")) columns = Math.min(3, columns);
    if (count > 0 && count < columns) columns = count;
    return Math.max(1, columns);
  }

  private void homeGrid(LinearLayout parent, List<AppCatalog.Entry> apps) {
    int count = columns("home", apps.size());
    for (int pos = 0; pos < apps.size(); ) {
      LinearLayout row = horizontal();
      row.setGravity(Gravity.CENTER);
      for (int col = 0; col < count; col++) {
        if (pos < apps.size()) row.addView(
          appIcon(apps.get(pos++), "home", false),
          new LinearLayout.LayoutParams(0, -2, 1)
        );
        else row.addView(
          new View(this),
          new LinearLayout.LayoutParams(0, 1, 1)
        );
      }
      add(parent, row, -2);
    }
  }

  private void library() {
    LinearLayout l = vertical();
    l.setPadding(dp(18), dp(8), dp(18), 0);
    body.addView(l, lp(-1, -1));
    brand(l, false);
    search = new EditText(this);
    search.setSingleLine(true);
    search.setTextSize(16);
    search.setTextColor(foreground);
    search.setHintTextColor(muted);
    search.setHint("Search installed apps…");
    search.setPadding(dp(15), 0, dp(15), 0);
    decorate(search, 20);
    search.setInputType(
      android.text.InputType.TYPE_CLASS_TEXT |
        android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    );
    add(l, search, dp(48));
    space(l, 8);
    libraryGrid = new GridView(this);
    libraryGrid.setVerticalScrollBarEnabled(false);
    int cols = columns("library", entries.size());
    libraryGrid.setNumColumns(cols);
    if (prefs.str("layout", "grid").equals("honey")) {
      libraryGrid.setStretchMode(GridView.NO_STRETCH);
      libraryGrid.setColumnWidth((int) (dp(widthDp() - 36) / (cols + .5f)));
      libraryGrid.setGravity(Gravity.LEFT);
    }
    if (
      !prefs.str("layout", "grid").equals("honey")
    ) libraryGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    libraryGrid.setVerticalSpacing(
      prefs.str("layout", "grid").equals("honey") ? 0 : dp(9)
    );
    libraryGrid.setHorizontalSpacing(dp(4));
    libraryGrid.setClipToPadding(true);
    libraryGrid.setPadding(0, dp(8), 0, dp(12));
    l.addView(libraryGrid, new LinearLayout.LayoutParams(-1, 0, 1));
    libraryAdapter = new AppAdapter(libraryGrid);
    libraryGrid.setAdapter(libraryAdapter);
    search.setText(libraryQuery);
    filterApps(libraryQuery);
    libraryGrid.setSelection(libraryPosition);
    root.requestFocus();
    search.addTextChangedListener(
      new TextWatcher() {
        public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

        public void onTextChanged(CharSequence s, int st, int b, int c) {
          libraryQuery = s.toString();
          libraryPosition = 0;
          filterApps(libraryQuery);
          ui.removeCallbacks(clearLibrarySearch);
          if (!libraryQuery.isEmpty()) ui.postDelayed(
            clearLibrarySearch,
            10000
          );
        }

        public void afterTextChanged(Editable e) {}
      }
    );
    TextView empty = text("No matching applications", 16, muted);
    empty.setGravity(Gravity.CENTER);
    add(l, empty, dp(60));
    libraryGrid.setEmptyView(empty);
  }

  private void filterApps(String query) {
    if (libraryAdapter == null) return;
    List<AppCatalog.Entry> filtered = new ArrayList<>();
    String q = query.trim().toLowerCase(Locale.ROOT);
    for (AppCatalog.Entry e : entries)
      if (e.label.toLowerCase(Locale.ROOT).contains(q)) filtered.add(e);
    libraryAdapter.apps = filtered;
    libraryAdapter.notifyDataSetChanged();
  }

  private final class AppAdapter extends BaseAdapter {

    private final GridView owner;

    AppAdapter(GridView view) {
      owner = view;
    }

    List<AppCatalog.Entry> apps = new ArrayList<>();

    @Override
    public int getCount() {
      return apps.size();
    }

    @Override
    public Object getItem(int position) {
      return apps.get(position);
    }

    @Override
    public long getItemId(int position) {
      return apps.get(position).id.hashCode();
    }

    @Override
    public View getView(int position, View convert, ViewGroup parent) {
      boolean honey = prefs.str("layout", "grid").equals("honey");
      AppCatalog.Entry e = apps.get(position);
      View v = convert;
      if (!(v instanceof LinearLayout)) v = appIcon(e, "library", honey);
      else {
        LinearLayout cell = (LinearLayout) v;
        catalog.bind((ImageView) cell.getChildAt(0), e);
        ((TextView) cell.getChildAt(1)).setText(e.label);
        cell.setContentDescription(e.label);
        cell.setOnClickListener(view -> launch(e));
        cell.setOnLongClickListener(view -> {
          blocked = true;
          appMenu(e);
          return true;
        });
      }
      if (honey) {
        LinearLayout cell = (LinearLayout) v;
        int pitch = owner.getColumnWidth(),
          height = (int) (pitch * .866f);
        cell.setPadding(0, 0, 0, 0);
        cell.setMinimumHeight(0);
        cell.setLayoutParams(new AbsListView.LayoutParams(-1, height));
        ImageView image = (ImageView) cell.getChildAt(0);
        int edge = Math.max(
          dp(24),
          Math.min(
            dp(iconDp("library", 0)),
            height - dp(prefs.num("label_size", 12) * 1.6f + 6)
          )
        );
        image.getLayoutParams().width = edge;
        image.getLayoutParams().height = edge;
        ((TextView) cell.getChildAt(1)).setMaxLines(1);
      }
      v.setTranslationX(
        honey && (position / Math.max(1, owner.getNumColumns())) % 2 == 1
          ? owner.getColumnWidth() / 2f
          : 0
      );
      return v;
    }
  }

  private void launch(AppCatalog.Entry e) {
    gestureDebug("application click");
    ComponentName component = ComponentName.unflattenFromString(e.id);
    if (component == null) return;
    try {
      Intent intent = new Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component)
        .addFlags(
          Intent.FLAG_ACTIVITY_NEW_TASK |
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        );
      ActivityOptions transition =
        animations() && prefs.bool("app_open_animations", true)
          ? ActivityOptions.makeCustomAnimation(
              this,
              android.R.anim.fade_in,
              android.R.anim.fade_out
            )
          : ActivityOptions.makeCustomAnimation(this, 0, 0);
      startActivity(intent, transition.toBundle());
      List<String> history = prefs.list("history");
      history.remove(e.id);
      history.add(0, e.id);
      int limit = prefs.num("history_limit", 20);
      if (history.size() > limit) history = new ArrayList<>(
        history.subList(0, limit)
      );
      prefs.list("history", history);
    } catch (RuntimeException ex) {
      gestureDebug(
        "application launch failed " + ex.getClass().getSimpleName()
      );
      toast("This application is unavailable");
      scanApps();
    }
  }

  private void appMenu(AppCatalog.Entry e) {
    new AlertDialog.Builder(this)
      .setTitle(e.label)
      .setItems(
        new String[] {
          prefs.list("home_apps").contains(e.id)
            ? "Remove from Home"
            : "Add to Home",
          prefs.list("dock_apps").contains(e.id)
            ? "Remove from Dock"
            : "Add to Dock",
          "Android app information",
        },
        (dialog, which) -> {
          if (which == 0) toggleShortcut("home_apps", e.id, 9);
          else if (which == 1) toggleShortcut("dock_apps", e.id, 4);
          else {
            ComponentName cn = ComponentName.unflattenFromString(e.id);
            if (cn != null) open(
              new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + cn.getPackageName())
              )
            );
          }
        }
      )
      .show();
  }

  private void toggleShortcut(String key, String id, int limit) {
    List<String> apps = prefs.list(key);
    if (apps.contains(id)) apps.remove(id);
    else {
      if (apps.size() >= limit) {
        toast("Remove a shortcut first (maximum " + limit + ")");
        return;
      }
      apps.add(id);
    }
    prefs.list(key, apps);
    toast("Shortcuts saved");
    if (!page.equals("library")) redraw();
  }

  private void editHome() {
    LinearLayout l = scroll();
    heading(l, "CUSTOMIZE", editing ? "Dock shortcuts" : "Home shortcuts");
    add(
      l,
      button(editing ? "Edit Home shortcuts" : "Edit Dock shortcuts", () -> {
        editing = !editing;
        redraw();
      }),
      -2
    );
    space(l, 10);
    String key = editing ? "dock_apps" : "home_apps";
    List<String> picked = prefs.list(key);
    for (String id : picked) {
      AppCatalog.Entry item = entry(id);
      if (item == null) continue;
      action(l, "Arrange " + item.label, "Move earlier, later or remove", () ->
        new AlertDialog.Builder(this)
          .setTitle(item.label)
          .setItems(
            new String[] { "Move earlier", "Move later", "Remove" },
            (d, which) -> {
              List<String> order = prefs.list(key);
              int at = order.indexOf(id);
              if (at < 0) return;
              if (which == 2) order.remove(at);
              else {
                int target = Math.max(
                  0,
                  Math.min(order.size() - 1, at + (which == 0 ? -1 : 1))
                );
                Collections.swap(order, at, target);
              }
              prefs.list(key, order);
              redraw();
            }
          )
          .show()
      );
    }

    for (AppCatalog.Entry e : entries)
      action(
        l,
        (picked.contains(e.id) ? "✓  " : "＋  ") + e.label,
        picked.contains(e.id) ? "Remove shortcut" : "Add shortcut",
        () -> toggleShortcut(key, e.id, editing ? 4 : 9)
      );
  }

  private void health() {
    LinearLayout l = scroll();
    brand(l, false);
    heading(l, "EAGLEPORT / DEVICE CENTER", "Phone Status");
    Intent b = battery();
    int p = batteryPercent(b);
    LinearLayout hero = card(l);
    LinearLayout row = horizontal();
    row.addView(
      new Glass.BatteryRing(this, p, accent, foreground),
      lp(dp(130), dp(140))
    );
    gap(row, 15);
    LinearLayout labels = vertical();
    row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    add(labels, title(charging(b) ? "Charging" : "On battery", 18), -2);
    space(labels, 10);
    int temp =
      b == null
        ? Integer.MIN_VALUE
        : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
    add(
      labels,
      text(
        temp == Integer.MIN_VALUE
          ? "Temperature unavailable"
          : String.format(Locale.getDefault(), "%.1f°C", temp / 10f),
        20,
        foreground
      ),
      -2
    );
    add(labels, text("Battery temperature", 11, muted), -2);
    space(labels, 10);
    int health = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
    add(labels, text("Health: " + batteryHealth(health), 12, muted), -2);
    add(hero, row, -2);
    ActivityManager manager = (ActivityManager) getSystemService(
      ACTIVITY_SERVICE
    );
    if (manager != null) {
      ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
      manager.getMemoryInfo(memory);
      metric(
        l,
        "Memory",
        formatBytes(memory.availMem) + " available",
        formatBytes(memory.totalMem) + " total RAM",
        (int) (((memory.totalMem - memory.availMem) * 100) /
          Math.max(1, memory.totalMem))
      );
    }
    StatFs disk = new StatFs(getFilesDir().getAbsolutePath());
    long total = disk.getTotalBytes(),
      free = disk.getAvailableBytes();
    metric(
      l,
      "Internal storage",
      formatBytes(total - free) + " used",
      formatBytes(free) + " available of " + formatBytes(total),
      (int) (((total - free) * 100) / Math.max(1, total))
    );
    Compatibility capabilities = new Compatibility(this);
    android.os.Debug.MemoryInfo own = new android.os.Debug.MemoryInfo();
    android.os.Debug.getMemoryInfo(own);
    metric(
      l,
      "Launcher process",
      formatBytes(own.getTotalPss() * 1024L),
      "Process PSS · separate from device RAM",
      0
    );
    action(
      l,
      "Display and compatibility",
      capabilities.width +
        " × " +
        capabilities.height +
        " · " +
        capabilities.density +
        " dpi · API " +
        Build.VERSION.SDK_INT +
        " · " +
        (capabilities.lowRam ? "Android low-RAM" : "standard memory class"),
      () ->
        toast(
          "Blur: " +
            capabilities.blur +
            " · processors: " +
            capabilities.processors
        )
    );
    action(
      l,
      "Android " + Build.VERSION.RELEASE,
      Build.MANUFACTURER + " · " + Build.MODEL,
      () -> open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    );
    action(
      l,
      profile.label(),
      "Selected: " + profile.selected + " · effective settings shown above",
      () -> go("settings")
    );
    add(l, primary("Launcher Settings   ›", () -> go("settings")), -2);
  }

  private String batteryHealth(int value) {
    switch (value) {
      case BatteryManager.BATTERY_HEALTH_GOOD:
        return "Good";
      case BatteryManager.BATTERY_HEALTH_OVERHEAT:
        return "Overheated";
      case BatteryManager.BATTERY_HEALTH_COLD:
        return "Cold";
      case BatteryManager.BATTERY_HEALTH_DEAD:
        return "Needs service";
      case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE:
        return "Over voltage";
      case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE:
        return "Failure reported";
      default:
        return "Unavailable";
    }
  }

  private String formatBytes(long bytes) {
    return android.text.format.Formatter.formatShortFileSize(this, bytes);
  }

  private void metric(
    LinearLayout l,
    String label,
    String value,
    String detail,
    int percent
  ) {
    LinearLayout c = card(l);
    add(c, text(label.toUpperCase(Locale.ROOT), 11, accent), -2);
    space(c, 5);
    add(c, title(value, 23), -2);
    space(c, 5);
    add(c, text(detail, 12, muted), -2);
    add(c, meter(percent, accent), dp(16));
  }

  private void control() {
    LinearLayout l = scroll();
    brand(l, false);
    heading(l, "QUICK CONTROLS", "Control Center");
    ConnectivityManager connectivity = (ConnectivityManager) getSystemService(
      CONNECTIVITY_SERVICE
    );
    NetworkCapabilities network =
      connectivity == null
        ? null
        : connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
    boolean wifi =
        network != null &&
        network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
      mobile =
        network != null &&
        network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
    String[] names = {
      "Wi-Fi",
      "Bluetooth",
      "Mobile data",
      "Airplane mode",
      "Do Not Disturb",
      "Hotspot",
    };
    int[] symbols = {
      R.drawable.ic_wifi,
      R.drawable.ic_bluetooth,
      R.drawable.ic_mobile,
      R.drawable.ic_plane,
      R.drawable.ic_moon,
      R.drawable.ic_hotspot,
    };
    boolean airplane =
      Settings.Global.getInt(
        getContentResolver(),
        Settings.Global.AIRPLANE_MODE_ON,
        0
      ) == 1;
    NotificationManager manager = (NotificationManager) getSystemService(
      NOTIFICATION_SERVICE
    );
    int interruption =
      manager == null
        ? NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        : manager.getCurrentInterruptionFilter();
    boolean dnd =
      interruption == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
      interruption == NotificationManager.INTERRUPTION_FILTER_NONE ||
      interruption == NotificationManager.INTERRUPTION_FILTER_ALARMS;
    String[] state = {
      wifi ? "Connected" : "Android Wi-Fi settings",
      "Android Bluetooth settings",
      mobile ? "Connected" : "Android mobile settings",
      airplane ? "On" : "Off",
      dnd ? "Active" : "Android sound settings",
      "Android hotspot settings",
    };
    String[] actions = {
      Build.VERSION.SDK_INT >= 29
        ? Settings.Panel.ACTION_WIFI
        : Settings.ACTION_WIFI_SETTINGS,
      Settings.ACTION_BLUETOOTH_SETTINGS,
      Build.VERSION.SDK_INT >= 29
        ? Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        : Settings.ACTION_WIRELESS_SETTINGS,
      Settings.ACTION_AIRPLANE_MODE_SETTINGS,
      "android.settings.ZEN_MODE_SETTINGS",
      "android.settings.TETHER_SETTINGS",
    };
    int controlColumns = prefs.num("control_columns", 3);
    for (int i = 0; i < names.length; i += controlColumns) {
      LinearLayout row = horizontal();
      for (int j = i; j < Math.min(i + controlColumns, names.length); j++) {
        if (!prefs.bool("control_" + j, true)) continue;
        final String setting = actions[j];
        LinearLayout tile = vertical();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(4), dp(12), dp(4), dp(12));
        decorate(tile, 19);
        ImageView symbol = new ImageView(this);
        symbol.setImageResource(symbols[j]);
        symbol.setTag("accent_icon");
        symbol.setImageTintList(ColorStateList.valueOf(accent));
        symbol.setPadding(0, dp(3), 0, dp(3));
        add(tile, symbol, dp(prefs.num("control_icon", 38)));
        TextView name = title(names[j], 12);
        name.setGravity(Gravity.CENTER);
        add(tile, name, dp(33));
        TextView info = text(state[j], 10, muted);
        info.setGravity(Gravity.CENTER);
        info.setMaxLines(2);
        add(tile, info, dp(32));
        tile.setFocusable(true);
        tile.setContentDescription(names[j] + ". " + state[j]);
        tile.setOnClickListener(v -> open(new Intent(setting)));
        tile.setMinimumHeight(dp(prefs.num("control_card", 130)));
        row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        if (j < i + controlColumns - 1) gap(
          row,
          prefs.num("control_spacing", 8)
        );
      }
      add(l, row, -2);
      space(l, 10);
    }
    LinearLayout sliders = card(l);
    int brightness = Settings.System.getInt(
      getContentResolver(),
      Settings.System.SCREEN_BRIGHTNESS,
      128
    );
    sliderControl(
      sliders,
      "Brightness · launcher window",
      1,
      100,
      Math.round((brightness * 100f) / 255f),
      value -> {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = value / 100f;
        getWindow().setAttributes(attributes);
      }
    );
    AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
    if (audio != null) sliderControl(
      sliders,
      "Media volume",
      0,
      audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
      audio.getStreamVolume(AudioManager.STREAM_MUSIC),
      value -> {
        try {
          audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
        } catch (SecurityException e) {
          toast("Android did not allow volume control");
        }
      }
    );
    if (prefs.bool("control_media", true)) mediaCard(l);
    action(
      l,
      "Notifications",
      "Your active notifications, with optional Android access",
      () -> go("notifications")
    );
    ImageView dismiss = iconButton(
      R.drawable.ic_up,
      "Dismiss Control Center",
      this::onBackPressed
    );
    LinearLayout.LayoutParams dismissParams = lp(dp(48), dp(48));
    dismissParams.gravity = Gravity.CENTER;
    l.addView(dismiss, dismissParams);
  }

  private String activePreviewKey;
  private PopupWindow livePreview;
  private LinearLayout previewContent;
  private final Map<View, Float> previewAlphas = new IdentityHashMap<>();

  private void sliderControl(
    LinearLayout parent,
    String name,
    int min,
    int max,
    int current,
    IntConsumer change
  ) {
    TextView label = text(name + "  " + current, 12, muted);
    add(parent, label, -2);
    SeekBar slider = new SeekBar(this);
    slider.setMax(max - min);
    slider.setProgress(Math.max(0, current - min));
    slider.setProgressTintList(ColorStateList.valueOf(accent));
    GradientDrawable thumb = new GradientDrawable();
    thumb.setShape(GradientDrawable.OVAL);
    thumb.setColor(accent);
    thumb.setStroke(dp(1), Color.WHITE);
    thumb.setSize(dp(16), dp(16));
    slider.setThumb(thumb);
    slider.setContentDescription(name);
    add(parent, slider, dp(48));
    slider.setOnSeekBarChangeListener(
      new SeekBar.OnSeekBarChangeListener() {
        public void onProgressChanged(
          SeekBar bar,
          int value,
          boolean fromUser
        ) {
          if (fromUser) {
            label.setText(name + "  " + (value + min));
            change.accept(value + min);
            if (livePreview != null) fillPreview();
          }
        }

        public void onStartTrackingTouch(SeekBar bar) {
          if (
            page.startsWith("settings:") && previewKey(name) != null
          ) beginPreview(bar, name);
        }

        public void onStopTrackingTouch(SeekBar bar) {
          endPreview();
        }
      }
    );
  }

  private String previewKey(String name) {
    String n = name.toLowerCase(Locale.ROOT);
    return n.contains("icon") ||
      n.contains("label") ||
      n.contains("spacing") ||
      n.contains("card") ||
      n.contains("opacity") ||
      n.contains("indicator") ||
      n.contains("glass")
      ? name
      : null;
  }

  private void beginPreview(SeekBar bar, String name) {
    endPreview();
    activePreviewKey = name;
    if (pageScroll != null) {
      ViewGroup settings = (ViewGroup) pageScroll.getChildAt(0);
      for (int i = 0; i < settings.getChildCount(); i++) {
        View c = settings.getChildAt(i);
        if (!isAncestor(c, bar)) {
          previewAlphas.put(c, c.getAlpha());
          c.setAlpha(0);
        }
      }
    }
    previewContent = vertical();
    previewContent.setPadding(dp(12), dp(10), dp(12), dp(10));
    previewContent.setBackground(panel(22));
    int[] pos = new int[2];
    bar.getLocationOnScreen(pos);
    int[] origin = new int[2];
    root.getLocationOnScreen(origin);
    int first = origin[1] + root.getPaddingTop() + dp(8);
    int last = origin[1] + root.getHeight() - root.getPaddingBottom() - dp(56);
    int above = pos[1] - first - dp(12),
      below = last - pos[1] - bar.getHeight() - dp(12);
    int height = Math.max(dp(90), Math.max(above, below));
    int top = above >= below ? first : pos[1] + bar.getHeight() + dp(12);
    livePreview = new PopupWindow(
      previewContent,
      Math.max(dp(200), body.getWidth() - dp(24)),
      height,
      false
    );
    livePreview.setTouchable(false);
    livePreview.setClippingEnabled(true);
    livePreview.showAtLocation(
      root,
      Gravity.TOP | Gravity.CENTER_HORIZONTAL,
      0,
      Math.max(root.getPaddingTop(), top)
    );
    fillPreview();
  }

  private boolean isAncestor(View parent, View child) {
    for (View v = child; v != null; ) {
      if (v == parent) return true;
      android.view.ViewParent p = v.getParent();
      v = p instanceof View ? (View) p : null;
    }
    return false;
  }

  private void untrack(View v) {
    surfaces.remove(v);
    if (v instanceof TextView) tones.remove((TextView) v);
    if (v instanceof ViewGroup) for (
      int i = 0;
      i < ((ViewGroup) v).getChildCount();
      i++
    ) untrack(((ViewGroup) v).getChildAt(i));
  }

  private View buildPageContent(String destination) {
    LinearLayout originalBody = body,
      originalNotifications = notificationList;
    ScrollView originalScroll = pageScroll;
    EditText originalSearch = search;
    GridView originalGrid = libraryGrid;
    AppAdapter originalAdapter = libraryAdapter;
    TextView originalClock = clock,
      originalDate = date,
      originalBattery = batteryText,
      originalProfile = profileInformation;
    ProgressBar originalBar = batteryBar;
    View originalWallpaperPreview = wallpaperPreview;
    MediaController originalMedia = observedMedia;
    MediaController.Callback originalCallback = mediaCallback;
    String originalPage = page;
    LinearLayout content = vertical();
    try {
      body = content;
      page = destination;
      pageScroll = null;
      search = null;
      libraryGrid = null;
      libraryAdapter = null;
      clock = null;
      date = null;
      batteryText = null;
      batteryBar = null;
      notificationList = null;
      wallpaperPreview = null;
      observedMedia = null;
      mediaCallback = null;
      switch (destination) {
        case "library":
          library();
          break;
        case "health":
          health();
          break;
        case "control":
          control();
          break;
        case "notifications":
          notifications();
          break;
        case "recents":
          recents();
          break;
        case "welcome":
          welcome();
          break;
        case "recovery":
          recovery();
          break;
        case "lock":
          lockPreview();
          break;
        case "edit":
          editHome();
          break;
        default:
          if (destination.startsWith("settings")) settingsPage();
          else home();
      }
      updateClock();
      updateBattery();
      return content;
    } finally {
      stopMedia();
      body = originalBody;
      page = originalPage;
      notificationList = originalNotifications;
      pageScroll = originalScroll;
      search = originalSearch;
      libraryGrid = originalGrid;
      libraryAdapter = originalAdapter;
      clock = originalClock;
      date = originalDate;
      batteryText = originalBattery;
      batteryBar = originalBar;
      wallpaperPreview = originalWallpaperPreview;
      observedMedia = originalMedia;
      mediaCallback = originalCallback;
      profileInformation = originalProfile;
    }
  }

  private void addPagePreview(String destination) {
    final int width = Math.max(dp(200), body.getWidth());
    final int height = Math.max(dp(300), body.getHeight());
    FrameLayout stage = new FrameLayout(this) {
      @Override
      public boolean onInterceptTouchEvent(MotionEvent event) {
        return true;
      }

      @Override
      public boolean onTouchEvent(MotionEvent event) {
        return true;
      }
    };
    FrameLayout canvas = new FrameLayout(this);
    canvas.setBackground(
      new Glass.Wall(
        base,
        accent,
        prefs.bool("custom_wall", false) ? wallImage : null,
        prefs.bool("wall_fit", false),
        prefs.bool("wall_tint", false) ? 50 : 0,
        prefs.num("wall_opacity", 100),
        profile.feature("background")
      )
    );
    canvas.addView(
      buildPageContent(destination),
      new FrameLayout.LayoutParams(-1, -1)
    );
    stage.addView(canvas, new FrameLayout.LayoutParams(width, height));
    stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
      float scale = Math.min((r - l) / (float) width, (b - t) / (float) height);
      canvas.setPivotX(0);
      canvas.setPivotY(0);
      canvas.setScaleX(scale);
      canvas.setScaleY(scale);
      canvas.setTranslationX((r - l - width * scale) / 2);
    });
    previewContent.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  private void showLayoutPreview(String name) {
    endPreview();
    activePreviewKey = name;
    LinearLayout content = vertical();
    content.setPadding(dp(12), dp(12), dp(12), dp(12));
    previewContent = content;
    AlertDialog dialog = new AlertDialog.Builder(this)
      .setTitle(name)
      .setView(content)
      .setPositiveButton("Close", null)
      .create();
    dialog.setOnShowListener(d -> {
      content.getLayoutParams().height = Math.max(
        dp(260),
        (body.getHeight() * 3) / 4
      );
      content.requestLayout();
      fillPreview();
    });
    dialog.setOnDismissListener(d -> {
      untrack(content);
      if (previewContent == content) previewContent = null;
    });
    dialog.show();
  }

  private void fillPreview() {
    if (previewContent == null) return;
    for (int i = 0; i < previewContent.getChildCount(); i++) untrack(
      previewContent.getChildAt(i)
    );
    previewContent.removeAllViews();
    add(
      previewContent,
      title(activePreviewKey + " · live preview", 14),
      dp(30)
    );
    String where = activePreviewKey.toLowerCase(Locale.ROOT).contains("dock")
      ? "dock"
      : activePreviewKey.toLowerCase(Locale.ROOT).contains("library")
        ? "library"
        : "home";
    String key = activePreviewKey.toLowerCase(Locale.ROOT);
    if (key.contains("indicator") || key.contains("navigation")) {
      LinearLayout originalRoot = root,
        originalNav = nav;
      LinearLayout previewRoot = vertical();
      try {
        root = previewRoot;
        bottom();
      } finally {
        root = originalRoot;
        nav = originalNav;
      }
      add(previewContent, previewRoot, dp(80));
      add(
        previewContent,
        text(
          "Launcher controls. Android manages device-wide navigation.",
          12,
          muted
        ),
        -2
      );
      return;
    }
    if (key.startsWith("control")) {
      addPagePreview("control");
      return;
    }
    if (key.startsWith("recent")) {
      addPagePreview("recents");
      return;
    }
    if (key.contains("library")) {
      addPagePreview("library");
      return;
    }
    if (key.contains("opacity") || key.contains("glass")) {
      applyLiveNow();
      addPagePreview("home");
      return;
    }
    addPagePreview("home");
  }

  private void endPreview() {
    if (previewContent != null) untrack(previewContent);
    if (livePreview != null) livePreview.dismiss();
    livePreview = null;
    previewContent = null;
    for (Map.Entry<View, Float> e : previewAlphas.entrySet())
      e.getKey().setAlpha(e.getValue());
    previewAlphas.clear();
  }

  private MediaController observedMedia;
  private MediaController.Callback mediaCallback;

  private void stopMedia() {
    if (observedMedia != null && mediaCallback != null) try {
      observedMedia.unregisterCallback(mediaCallback);
    } catch (RuntimeException ignored) {}
    observedMedia = null;
    mediaCallback = null;
  }

  private void mediaCard(LinearLayout parent) {
    LinearLayout c = card(parent);
    add(c, text("NOW PLAYING", 10, accent), -2);
    MediaController controller = null;
    if (
      prefs.bool("feature_notifications", false) &&
      NotificationBridge.granted(this)
    ) {
      try {
        MediaSessionManager sessions = (MediaSessionManager) getSystemService(
          MEDIA_SESSION_SERVICE
        );
        if (sessions != null) {
          List<MediaController> all = sessions.getActiveSessions(
            new ComponentName(this, NotificationBridge.class)
          );
          if (!all.isEmpty()) controller = all.get(0);
        }
      } catch (SecurityException ignored) {}
    }
    if (controller == null) {
      add(c, title("No active media session", 17), dp(40));
      add(
        c,
        text(
          "Media controls appear for supported players when notification access is enabled.",
          12,
          muted
        ),
        -2
      );
      return;
    }
    final MediaController active = controller;
    if (prefs.bool("media_artwork", true)) {
      MediaMetadata metadata = active.getMetadata();
      Bitmap art =
        metadata == null
          ? null
          : metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
      if (art == null && metadata != null) art = metadata.getBitmap(
        MediaMetadata.METADATA_KEY_ART
      );
      if (art != null) {
        ImageView artwork = new ImageView(this);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.setImageBitmap(art);
        add(c, artwork, dp(90));
      }
    }
    MediaMetadata meta = active.getMetadata();
    String name =
      meta == null
        ? "Media playback"
        : meta.getString(MediaMetadata.METADATA_KEY_TITLE);
    TextView mediaTitle = title(name == null ? "Media playback" : name, 18);
    add(c, mediaTitle, dp(40));
    MediaMetadata mediaMeta = active.getMetadata();
    long duration =
      mediaMeta == null
        ? 0
        : mediaMeta.getLong(MediaMetadata.METADATA_KEY_DURATION);
    PlaybackState playback = active.getPlaybackState();
    int position = playback == null ? 0 : (int) (playback.getPosition() / 1000);
    TextView progress = text(
      position + " / " + duration / 1000 + " seconds",
      11,
      muted
    );
    add(c, progress, -2);
    if (
      duration > 0 &&
      playback != null &&
      (playback.getActions() & PlaybackState.ACTION_SEEK_TO) != 0
    ) sliderControl(
      c,
      "Playback position",
      0,
      (int) Math.min(Integer.MAX_VALUE, duration / 1000),
      position,
      value -> {
        try {
          active.getTransportControls().seekTo(value * 1000L);
        } catch (RuntimeException ignored) {}
      }
    );
    stopMedia();
    observedMedia = active;
    mediaCallback = new MediaController.Callback() {
      @Override
      public void onMetadataChanged(MediaMetadata metadata) {
        if (alive && page.equals("control") && metadata != null) {
          String t = metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
          mediaTitle.setText(t == null ? "Media playback" : t);
        }
      }

      @Override
      public void onPlaybackStateChanged(PlaybackState state) {
        if (alive && page.equals("control") && state != null) progress.setText(
          state.getPosition() / 1000 + " / " + duration / 1000 + " seconds"
        );
      }
    };
    active.registerCallback(mediaCallback, ui);
    String artist =
      meta == null ? null : meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
    if (artist != null) add(c, text(artist, 12, muted), -2);
    LinearLayout buttons = horizontal();
    buttons.addView(
      button("|◀", () -> mediaAction(active, 0)),
      new LinearLayout.LayoutParams(0, dp(48), 1)
    );
    gap(buttons, 8);
    buttons.addView(
      button("Play / Pause", () -> mediaAction(active, 1)),
      new LinearLayout.LayoutParams(0, dp(48), 2)
    );
    gap(buttons, 8);
    buttons.addView(
      button("▶|", () -> mediaAction(active, 2)),
      new LinearLayout.LayoutParams(0, dp(48), 1)
    );
    add(c, buttons, -2);
  }

  private void mediaAction(MediaController controller, int action) {
    try {
      PlaybackState state = controller.getPlaybackState();
      long supported = state == null ? 0 : state.getActions();
      MediaController.TransportControls controls =
        controller.getTransportControls();
      if (
        action == 0 && (supported & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0
      ) controls.skipToPrevious();
      else if (
        action == 2 && (supported & PlaybackState.ACTION_SKIP_TO_NEXT) != 0
      ) controls.skipToNext();
      else if (action == 1) {
        if (
          state != null &&
          state.getState() == PlaybackState.STATE_PLAYING &&
          (supported &
            (PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)) !=
            0
        ) controls.pause();
        else if (
          (supported &
            (PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_PAUSE)) !=
          0
        ) controls.play();
        else toast("This player does not support that control");
      } else toast("This player does not support that control");
    } catch (RuntimeException e) {
      toast("Media session is no longer available");
    }
  }

  private void notifications() {
    LinearLayout l = scroll();
    brand(l, false);
    heading(l, "LOCAL TO YOUR PHONE", "Notifications");
    notificationList = vertical();
    add(l, notificationList, -2);
    fillNotifications();
    action(
      l,
      "Open Control Center",
      "Connectivity, brightness, volume and media",
      () -> go("control")
    );
  }

  private void fillNotifications() {
    if (notificationList == null) return;
    for (int i = 0; i < notificationList.getChildCount(); i++) untrack(
      notificationList.getChildAt(i)
    );
    notificationList.removeAllViews();
    if (
      !prefs.bool("feature_notifications", false) ||
      !NotificationBridge.granted(this)
    ) {
      LinearLayout info = card(notificationList);
      add(info, title("Your notifications, together", 20), -2);
      space(info, 8);
      add(
        info,
        text(
          "Optional notification access lets EaglePort display and dismiss notifications and" +
            " control supported media. Content stays on this phone and is never saved by" +
            " the launcher.",
          14,
          muted
        ),
        -2
      );
      space(info, 12);
      add(
        info,
        primary("Choose notification access", this::notificationAccess),
        -2
      );
      return;
    }
    List<StatusBarNotification> notifications = NotificationBridge.active();
    if (notifications.isEmpty()) {
      LinearLayout empty = card(notificationList);
      add(
        empty,
        title(
          NotificationBridge.ready() ? "All caught up" : "Waiting for Android",
          23
        ),
        -2
      );
      add(
        empty,
        text(
          NotificationBridge.ready()
            ? "No active notifications. Enjoy a little quiet."
            : "Android is connecting the optional notification listener. Some low-memory" +
                " devices limit this feature.",
          14,
          muted
        ),
        -2
      );
      return;
    }
    add(
      notificationList,
      button("Dismiss eligible notifications", () -> {
        for (StatusBarNotification n : NotificationBridge.active())
          if (n.isClearable()) NotificationBridge.dismiss(n.getKey());
      }),
      -2
    );
    space(notificationList, 12);
    if (prefs.bool("notification_grouping", true)) notifications.sort(
      java.util.Comparator.comparing(StatusBarNotification::getPackageName)
    );
    String lastNotificationPackage = "";
    for (StatusBarNotification sbn : notifications) {
      if (
        prefs.bool("notification_grouping", true) &&
        !sbn.getPackageName().equals(lastNotificationPackage)
      ) {
        lastNotificationPackage = sbn.getPackageName();
        section(notificationList, lastNotificationPackage);
      }
      Notification notification = sbn.getNotification();
      LinearLayout c = card(notificationList);
      LinearLayout header = horizontal();
      ImageView icon = new ImageView(this);
      String app = sbn.getPackageName();
      try {
        android.content.pm.ApplicationInfo info =
          getPackageManager().getApplicationInfo(sbn.getPackageName(), 0);
        app = getPackageManager().getApplicationLabel(info).toString();
        icon.setImageDrawable(getPackageManager().getApplicationIcon(info));
      } catch (
        android.content.pm.PackageManager.NameNotFoundException ignored
      ) {}
      header.addView(icon, lp(dp(36), dp(36)));
      gap(header, 10);
      header.addView(title(app, 13), new LinearLayout.LayoutParams(0, -2, 1));
      header.addView(
        text(
          DateUtils.getRelativeTimeSpanString(
            sbn.getPostTime(),
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
          ).toString(),
          10,
          muted
        ),
        lp(-2, -2)
      );
      add(c, header, -2);
      space(c, 8);
      CharSequence title = notification.extras.getCharSequence(
          Notification.EXTRA_TITLE
        ),
        message = notification.extras.getCharSequence(
          Notification.EXTRA_BIG_TEXT
        );
      if (message == null) message = notification.extras.getCharSequence(
        Notification.EXTRA_TEXT
      );
      if (prefs.bool("notification_private", false)) {
        title = "Notification content hidden";
        message = null;
      }
      if (title != null) add(c, title(title.toString(), 16), -2);
      if (message != null) {
        TextView content = text(message.toString(), 13, muted);
        content.setMaxLines(5);
        content.setEllipsize(TextUtils.TruncateAt.END);
        add(c, content, -2);
      }
      LinearLayout actions = horizontal();
      if (notification.contentIntent != null) actions.addView(
        button("Open", () -> {
          try {
            notification.contentIntent.send();
          } catch (PendingIntent.CanceledException e) {
            toast("Notification is no longer available");
          }
        }),
        new LinearLayout.LayoutParams(0, dp(48), 1)
      );
      if (sbn.isClearable()) {
        gap(actions, 8);
        actions.addView(
          button("Dismiss", () -> NotificationBridge.dismiss(sbn.getKey())),
          new LinearLayout.LayoutParams(0, dp(48), 1)
        );
      }
      add(c, actions, -2);
    }
  }

  private void notificationAccess() {
    new AlertDialog.Builder(this)
      .setTitle("Optional notification access")
      .setMessage(
        "Android will ask you to grant EaglePort access to notifications. This shows active" +
          " notifications and supported media locally. You can disable mirroring in" +
          " Launcher Settings or revoke access in Android at any time."
      )
      .setNegativeButton("Not now", null)
      .setPositiveButton("Open Android settings", (d, w) -> {
        prefs.put("feature_notifications", true);
        open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
      })
      .show();
  }

  private void recents() {
    LinearLayout l = vertical();
    l.setPadding(dp(18), dp(8), dp(18), 0);
    body.addView(l, lp(-1, -1));
    heading(l, "LAUNCH HISTORY", "Recent Apps");
    String style = prefs.str("recent_layout", "layered");
    boolean horizontal = style.equals("horizontal"),
      compact = style.equals("grid"),
      layered = style.equals("layered");
    LinearLayout cards = horizontal ? horizontal() : vertical();
    if (horizontal) {
      HorizontalScrollView sc = new HorizontalScrollView(this);
      sc.setHorizontalScrollBarEnabled(false);
      sc.addView(cards, new HorizontalScrollView.LayoutParams(-2, -1));
      l.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
    } else {
      ScrollView sc = new ScrollView(this);
      sc.setVerticalScrollBarEnabled(false);
      sc.addView(cards);
      l.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
    }
    List<String> valid = new ArrayList<>();
    LinearLayout gridRow = null;
    for (String id : prefs.list("history")) {
      AppCatalog.Entry e = entry(id);
      if (e == null) continue;
      valid.add(id);
      LinearLayout c = vertical();
      c.setPadding(dp(14), dp(12), dp(14), dp(12));
      decorate(c, 24);
      LinearLayout head = horizontal();
      ImageView icon = new ImageView(this);
      catalog.bind(icon, e);
      head.addView(icon, lp(dp(compact ? 40 : 48), dp(compact ? 40 : 48)));
      gap(head, 10);
      TextView name = title(e.label, compact ? 14 : 18);
      head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
      add(c, head, -2);
      if (!compact) add(
        c,
        text("Application · launcher history", 11, muted),
        dp(24)
      );
      add(c, button("Reopen application", () -> launch(e)), dp(48));
      add(
        c,
        button("Remove from history", () -> {
          List<String> saved = prefs.list("history");
          saved.remove(id);
          prefs.list("history", saved);
          redraw();
        }),
        dp(48)
      );
      c.setOnClickListener(v -> launch(e));
      c.setContentDescription("Reopen " + e.label);
      if (compact) {
        if (gridRow == null || gridRow.getChildCount() == 2) {
          gridRow = horizontal();
          add(cards, gridRow, -2);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.setMargins(dp(3), dp(3), dp(3), dp(3));
        gridRow.addView(c, cp);
      } else {
        LinearLayout.LayoutParams cp = lp(
          horizontal
            ? dp(Math.min(prefs.num("recent_size", 200), widthDp() - 60))
            : -1,
          -2
        );
        int gap = prefs.num("recent_spacing", 12);
        cp.setMargins(
          layered ? dp((valid.size() % 3) * 5) : 0,
          layered && prefs.bool("feature_perspective", true) && valid.size() > 1
            ? -dp(20)
            : dp(gap),
          horizontal ? dp(gap) : 0,
          0
        );
        cards.addView(c, cp);
      }
    }
    if (loaded && !valid.equals(prefs.list("history"))) prefs.list(
      "history",
      valid
    );
    if (valid.isEmpty()) add(
      cards,
      text("Applications you launch with EaglePort appear here.", 16, muted),
      dp(100)
    );
    add(
      l,
      button("Clear launcher history", () -> {
        prefs.list("history", new ArrayList<>());
        redraw();
      }),
      dp(48)
    );
    add(
      l,
      text(
        "Clearing history does not close Android apps. Live task screenshots are unavailable to ordinary launchers.",
        11,
        muted
      ),
      -2
    );
  }

  private void settingsPage() {
    LinearLayout l = scroll();
    brand(l, false);
    heading(l, "MAKE YOUR PHONE YOUR OWN", "Launcher Settings");
    if (page.equals("settings")) {
      settingsIndex(l);
      return;
    }
    String category = page.substring("settings:".length());
    section(l, "Appearance");
    choice(
      l,
      "Theme",
      "theme",
      new String[] { "ocean", "emerald", "violet", "midnight", "sunset" },
      new String[] {
        "Ocean Glass",
        "Emerald Glass",
        "Aurora Violet",
        "Midnight",
        "Sunset Glow",
      },
      true
    );
    action(
      l,
      "Custom accent color",
      "Choose a #RRGGBB color",
      this::accentPicker
    );
    settingToggle(
      l,
      "Light appearance",
      "Use lighter theme surfaces",
      "light",
      false,
      true
    );
    settingSlider(l, "Glass opacity", "glass_alpha", 25, 100, 72, true);
    settingSlider(
      l,
      "Glass border intensity",
      "glass_border",
      0,
      100,
      62,
      true
    );
    section(l, "Wallpaper & colors");
    LinearLayout preview = card(l);
    wallpaperPreview = preview;
    surfaces.remove(preview);
    preview.setClipToOutline(true);
    preview.setOutlineProvider(
      new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
          outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
        }
      }
    );
    TextView previewLabel = title("Your wallpaper", 16);
    add(preview, previewLabel, dp(55));
    preview.setBackground(
      new Glass.Wall(
        base,
        accent,
        prefs.bool("custom_wall", false) ? wallImage : null,
        prefs.bool("wall_fit", false),
        prefs.bool("wall_tint", false) ? 50 : 0,
        prefs.num("wall_opacity", 100),
        true
      )
    );
    action(
      l,
      "Choose a photo",
      "Select an image with Android's photo picker",
      this::pickWallpaper
    );
    settingSlider(l, "Wallpaper opacity", "wall_opacity", 0, 100, 100, true);
    settingToggle(
      l,
      "Fit entire photo",
      "Off uses center crop",
      "wall_fit",
      false,
      true
    );
    settingToggle(
      l,
      "Wallpaper tint",
      "Add a subtle accent overlay",
      "wall_tint",
      false,
      true
    );
    action(
      l,
      "Restore default wallpaper",
      "Reveal the selected theme's flowing ocean gradient",
      () -> {
        prefs.put("custom_wall", false);
        applyLive();
        toast("Theme wallpaper restored");
      }
    );
    section(l, "Application customization");
    action(l, "Preview Home layout", "Real single-screen layout", () ->
      showLayoutPreview("Home layout")
    );
    action(
      l,
      "Preview Library layout",
      "Real installed applications and layout",
      () -> showLayoutPreview("Library layout")
    );
    settingSlider(l, "Global icon scale (%)", "icon_size", 65, 140, 100, false);
    settingSlider(l, "Home icon size (dp)", "home_icon", 36, 100, 64, false);
    settingSlider(
      l,
      "Library icon size (dp)",
      "library_icon",
      32,
      100,
      58,
      false
    );
    settingSlider(l, "Dock icon size (dp)", "dock_icon", 28, 76, 45, false);
    settingSlider(l, "App label size (sp)", "label_size", 10, 20, 12, false);
    settingToggle(
      l,
      "Adaptive application layout",
      "Fit icons to your display and shortcut count",
      "adaptive_layout",
      true,
      false
    );
    settingSlider(l, "Manual column count", "columns", 2, 8, 3, false);
    choice(
      l,
      "Library layout",
      "layout",
      new String[] { "grid", "honey" },
      new String[] { "Grid", "Honeycomb" },
      false
    );
    action(l, "Home shortcuts", "Choose up to nine apps on one screen", () -> {
      editing = false;
      go("edit");
    });
    action(l, "Dock shortcuts", "Choose up to four apps", () -> {
      editing = true;
      go("edit");
    });
    section(l, "Navigation");
    choice(
      l,
      "Gesture transition detail",
      "gesture_quality",
      new String[] { "off", "reduced", "standard" },
      new String[] { "Off", "Lightweight", "Full page preview" },
      false
    );
    settingToggle(
      l,
      "App opening animations",
      "Follow the performance profile and Android animation settings",
      "app_open_animations",
      true,
      false
    );
    settingToggle(
      l,
      "Gesture navigation",
      "Use three clean bottom gesture zones",
      "gesture",
      true,
      false
    );
    settingSlider(
      l,
      "Gesture distance (dp)",
      "gesture_threshold",
      35,
      100,
      54,
      false
    );
    settingSlider(
      l,
      "Bottom indicator width (dp)",
      "indicator_size",
      48,
      106,
      88,
      false
    );
    settingToggle(
      l,
      "Animations",
      "Also respects Android's reduced-motion setting",
      "feature_animations",
      true,
      false
    );
    settingSlider(
      l,
      "Transition duration (ms)",
      "transition_speed",
      100,
      450,
      220,
      false
    );
    action(
      l,
      "Welcome & Gesture Guide",
      "Reopen the current gesture lessons and setup",
      () -> {
        firstWelcome = false;
        welcomeStep = 0;
        go("welcome");
      }
    );
    section(l, "Performance");
    choice(
      l,
      "Performance profile",
      "performance",
      Compatibility.profiles(),
      Compatibility.labels(),
      true
    );
    add(
      l,
      text(
        "Custom Mode allows every feature to be adjusted. Widget, animation and background" +
          " preferences also reduce effects in preset modes. Blur requires Android 12 or" +
          " newer.",
        12,
        muted
      ),
      -2
    );
    String[] keys = {
      "blur",
      "glass",
      "widgets",
      "background",
      "high_quality",
      "recent_animations",
    };
    String[] labels = {
      "Wallpaper blur",
      "Glass effects",
      "Home widgets",
      "Background visual effects",
      "High-quality wallpaper",
      "Recent app transitions",
    };
    for (int i = 0; i < keys.length; i++) settingToggle(
      l,
      labels[i],
      keys[i].equals("widgets")
        ? "Applies in every profile"
        : keys[i].equals("background") || keys[i].equals("recent_animations")
          ? "Reduce effects in Balanced, Rich and Custom modes"
          : keys[i].equals("high_quality")
            ? "Custom Mode · applies on the next wallpaper load"
            : "Custom Mode feature",
      "feature_" + keys[i],
      !keys[i].equals("blur"),
      true
    );
    section(l, "System & maintenance");
    action(
      l,
      "Default launcher",
      "Select EaglePort as your Android Home app",
      this::chooseHome
    );
    settingToggle(
      l,
      "Notification mirroring",
      "Optional. Content stays local to this phone.",
      "feature_notifications",
      false,
      false
    );
    action(
      l,
      "Android notification access",
      NotificationBridge.granted(this)
        ? "Access granted · manage or revoke"
        : "Optional access is not granted",
      this::notificationAccess
    );
    action(
      l,
      "Android security",
      "Configure the system screen lock and device security",
      () -> open(new Intent(Settings.ACTION_SECURITY_SETTINGS))
    );
    action(
      l,
      "Watch-style lock preview",
      "Visual preview using Android's real security",
      () -> go("lock")
    );
    action(
      l,
      "Check for updates",
      "Installed v" + installedVersion() + " · official GitHub releases",
      this::checkUpdates
    );
    action(
      l,
      "Recovery",
      "Safe appearance mode and Android Home selection",
      () -> go("recovery")
    );
    action(
      l,
      "Reset appearance",
      "Keep shortcuts, launch history and onboarding status",
      () ->
        new AlertDialog.Builder(this)
          .setTitle("Reset appearance?")
          .setMessage(
            "Restore theme, wallpaper display and icon sizes. Your shortcuts and saved" +
              " photo file stay on this phone."
          )
          .setNegativeButton("Cancel", null)
          .setPositiveButton("Reset appearance", (d, w) -> {
            prefs.resetAppearance();
            redraw();
          })
          .show()
    );
    action(l, "About EaglePort OS", "Native Android launcher", () ->
      new AlertDialog.Builder(this)
        .setTitle("EaglePort OS")
        .setMessage(
          "Created by Ntirenganya Janvier and Mugisha Is'haq.\n\n" +
            "Ocean Glass launcher for Android 8 and newer. Android manages secure" +
            " authentication, app tasks and system-wide navigation."
        )
        .setPositiveButton("Close", null)
        .show()
    );
    section(l, "Control Center");
    action(
      l,
      "Preview Control Center",
      "Actual controls and supported media",
      () -> showLayoutPreview("Control Center layout")
    );
    settingSlider(
      l,
      "Control card height",
      "control_card",
      110,
      180,
      130,
      false
    );
    settingSlider(l, "Control icon size", "control_icon", 24, 64, 38, false);
    settingSlider(l, "Control spacing", "control_spacing", 0, 20, 8, false);
    settingSlider(l, "Control columns", "control_columns", 2, 4, 3, false);
    settingToggle(
      l,
      "Media panel",
      "Show real active sessions",
      "control_media",
      true,
      false
    );
    settingToggle(
      l,
      "Media artwork",
      "Skip artwork processing when disabled",
      "media_artwork",
      true,
      false
    );
    String[] controls = {
      "Wi-Fi",
      "Bluetooth",
      "Mobile data",
      "Airplane mode",
      "Do Not Disturb",
      "Hotspot",
    };
    for (int i = 0; i < controls.length; i++) settingToggle(
      l,
      controls[i],
      "Show settings shortcut",
      "control_" + i,
      true,
      false
    );
    section(l, "Recent Apps");
    action(
      l,
      "Preview Recent Apps",
      "Real history cards in the selected style",
      () -> showLayoutPreview("Recent Apps layout")
    );
    choice(
      l,
      "Recent Apps layout",
      "recent_layout",
      new String[] { "layered", "horizontal", "vertical", "grid" },
      new String[] {
        "Layered glass cards",
        "Horizontal cards",
        "Vertical cards",
        "Compact application grid",
      },
      false
    );
    settingSlider(l, "Recent card size", "recent_size", 100, 300, 200, false);
    settingSlider(l, "Recent card spacing", "recent_spacing", 0, 32, 12, false);
    settingSlider(l, "Recent history size", "history_limit", 5, 40, 20, false);
    section(l, "Notifications");
    settingToggle(
      l,
      "Group notifications",
      "Group active notifications by application",
      "notification_grouping",
      true,
      false
    );
    settingToggle(
      l,
      "Hide notification content",
      "Keep message previews private within EaglePort",
      "notification_private",
      false,
      false
    );
    section(l, "Keyboard");
    settingSlider(
      l,
      "Keyboard key text size",
      "keyboard_key_size",
      12,
      24,
      17,
      false
    );
    settingToggle(
      l,
      "Keyboard sound",
      "Use Android key-click feedback",
      "keyboard_sound",
      false,
      false
    );
    action(
      l,
      "Enable EaglePort Keyboard",
      "Optional Android input method",
      () -> open(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    );
    action(l, "Select keyboard", "Choose any enabled Android keyboard", () ->
      (
        (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)
      ).showInputMethodPicker()
    );
    settingSlider(
      l,
      "Keyboard height",
      "keyboard_height",
      180,
      340,
      240,
      false
    );
    settingToggle(
      l,
      "Keyboard vibration",
      "Short key feedback",
      "keyboard_vibration",
      false,
      false
    );
    section(l, "System & maintenance");
    action(
      l,
      "Export settings backup",
      "Settings and arrangements only; photo files stay on this phone",
      () ->
        open(
          new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/json")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE, "EaglePort-settings.json"),
          210
        )
    );
    action(
      l,
      "Restore settings backup",
      "Import an EaglePort JSON settings backup",
      () ->
        open(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("application/json")
            .addCategory(Intent.CATEGORY_OPENABLE),
          211
        )
    );

    settingToggle(
      l,
      "Automatic update checks",
      "Startup, connectivity and Android-scheduled background checks",
      "auto_updates",
      true,
      false
    );
    add(
      l,
      text(
        prefs.str("update_result", "No update check recorded yet"),
        12,
        muted
      ),
      -2
    );
    action(
      l,
      "Android navigation settings",
      "System-wide navigation remains controlled by Android",
      () -> {
        Intent system = new Intent("android.settings.GESTURE_SETTINGS");
        if (!Compatibility.resolves(this, system)) system = new Intent(
          Settings.ACTION_SETTINGS
        );
        open(system);
      }
    );
    section(l, "Performance dashboard");
    add(
      l,
      text(
        "These controls limit rendering detail. Performance profiles and device safety limits can reduce it further.",
        12,
        muted
      ),
      -2
    );
    choice(
      l,
      "Glass rendering quality",
      "glass_quality",
      new String[] { "off", "low", "high" },
      new String[] { "Flat", "Simple", "Layered" },
      true
    );
    choice(
      l,
      "Gradient complexity",
      "gradient_quality",
      new String[] { "off", "low", "high" },
      new String[] { "Solid colors", "Simple gradients", "Layered gradients" },
      true
    );
    choice(
      l,
      "Shadow quality",
      "shadow_quality",
      new String[] { "off", "low", "high" },
      new String[] { "Off", "Low", "High" },
      true
    );
    choice(
      l,
      "Blur quality",
      "blur_quality",
      new String[] { "off", "low", "medium", "high" },
      new String[] { "Off", "Low", "Medium", "High" },
      true
    );
    settingToggle(
      l,
      "Glass reflections",
      "Custom rendering detail",
      "feature_reflections",
      true,
      true
    );
    settingToggle(
      l,
      "Border glow",
      "Illuminated edges",
      "feature_glow",
      true,
      true
    );
    settingToggle(
      l,
      "Icon effects",
      "Glass icon containers",
      "feature_icon_effects",
      true,
      true
    );
    settingToggle(
      l,
      "Recent perspective",
      "Layered card offsets",
      "feature_perspective",
      true,
      false
    );
    choice(
      l,
      "Animation quality",
      "animation_quality",
      new String[] { "off", "reduced", "standard", "enhanced" },
      new String[] { "Off", "Reduced", "Standard", "Enhanced" },
      true
    );
    settingSlider(
      l,
      "Weather refresh (minutes)",
      "weather_refresh",
      15,
      240,
      60,
      false
    );

    profileInformation = text(profileDetails(), 14, muted);
    add(l, profileInformation, -2);
    settingSlider(l, "Icon cache (KiB)", "cache_kb", 512, 16384, 4096, true);
    settingSlider(
      l,
      "Wallpaper resolution edge",
      "wallpaper_edge",
      480,
      2560,
      1280,
      true
    );
    action(
      l,
      "Compare performance profiles",
      "Qualitative tendencies, not benchmark promises",
      () ->
        new AlertDialog.Builder(this)
          .setTitle("Performance profiles")
          .setMessage(
            "Automatic: stable capability-based choices.\nMaximum Performance: minimal effects, smaller images/cache.\nBattery Saver: minimal animation and background work.\nBalanced: moderate glass and transitions.\nMaximum Visual Quality: supported blur, illuminated glass, larger images.\nCustom: your individual feature choices.\n\nActual RAM, speed and energy savings depend on measured workload."
          )
          .setPositiveButton("Close", null)
          .show()
    );
    action(
      l,
      "Restore recommended performance",
      "Preserve wallpaper, shortcuts and appearance",
      () -> {
        prefs.put("performance", "auto");
        applyLive();
        toast("Automatic Optimization selected");
      }
    );
    section(l, "Home Screen");
    add(
      l,
      text(
        "Widgets adapt to available space so your selected apps and dock stay visible. Your widget choices remain saved.",
        12,
        muted
      ),
      -2
    );
    settingToggle(
      l,
      "Weather widget",
      "Optional network lookup for your manually selected coordinates",
      "widget_weather",
      false,
      false
    );
    action(
      l,
      "Weather location",
      "Enter latitude,longitude; no device location permission",
      () -> {
        EditText coordinates = new EditText(this);
        coordinates.setSingleLine(true);
        coordinates.setText(prefs.str("weather_coordinates", ""));
        new AlertDialog.Builder(this)
          .setTitle("Weather coordinates")
          .setMessage(
            "For example: latitude,longitude. Only the chosen coordinates are sent to Open-Meteo when the widget is enabled."
          )
          .setView(coordinates)
          .setNegativeButton("Cancel", null)
          .setPositiveButton("Save", (d, w) -> {
            try {
              String[] parts = coordinates.getText().toString().split(",");
              double lat = Double.parseDouble(parts[0].trim()),
                lon = Double.parseDouble(parts[1].trim());
              if (
                parts.length != 2 || Math.abs(lat) > 90 || Math.abs(lon) > 180
              ) throw new IllegalArgumentException();
              prefs.put("weather_coordinates", lat + "," + lon);
              prefs.put("weather_checked", "0");
            } catch (Exception e) {
              toast("Use valid latitude,longitude coordinates");
            }
          })
          .show();
      }
    );
    settingToggle(
      l,
      "Clock and date",
      "Home widget",
      "widget_clock",
      true,
      false
    );
    settingToggle(
      l,
      "Battery widget",
      "Home widget",
      "widget_battery",
      true,
      false
    );
    choice(
      l,
      "Home layout",
      "home_layout",
      new String[] { "grid", "honey" },
      new String[] { "Grid", "Honeycomb" },
      false
    );
    settingSlider(l, "Icon spacing", "icon_spacing", 0, 24, 8, false);
    filterSettingsCategory(l, category);
    space(l, 14);
    TextView credit = text(
      "EaglePort OS v2.0.1_Pro · By Ntirenganya Janvier Coder",
      11,
      muted
    );
    credit.setGravity(Gravity.CENTER);
    add(l, credit, -2);
  }

  private final String[] categoryNames = {
    "Appearance",
    "Home Screen",
    "App Library",
    "Navigation and Gestures",
    "Control Center",
    "Recent Apps",
    "Notifications",
    "Keyboard",
    "Performance and Optimization",
    "Updates and System",
    "Help and About",
  };
  private final String[] categoryKeywords = {
    "theme light dark wallpaper opacity accent color glass blur border",
    "home selected apps arrangement dock honeycomb icon size widgets spacing",
    "library app labels columns search layout honeycomb icon size",
    "navigation gestures indicator tutorial system animation transitions motion app opening gesture transition detail",
    "control wifi bluetooth brightness media volume icon size",
    "recent history cards layout spacing",
    "notification access mirroring privacy",
    "keyboard typing height vibration enable select",
    "performance optimization automatic maximum battery balanced quality custom cache blur reflections shadow gradient animation memory resolution background refresh",
    "updates version default launcher recovery reset system security backup restore",
    "help about welcome guide tutorial permissions",
  };

  private void settingsIndex(LinearLayout l) {
    EditText find = new EditText(this);
    find.setSingleLine(true);
    find.setHint("Search launcher settings");
    find.setTextColor(foreground);
    find.setHintTextColor(muted);
    decorate(find, 20);
    add(l, find, dp(48));
    LinearLayout results = vertical();
    add(l, results, -2);
    Runnable fill = () -> {
      results.removeAllViews();
      String q = find.getText().toString().trim().toLowerCase(Locale.ROOT);
      for (int i = 0; i < categoryNames.length; i++) {
        final int index = i;
        if (
          (categoryNames[i] + " " + categoryKeywords[i])
            .toLowerCase(Locale.ROOT)
            .contains(q)
        ) action(results, categoryNames[i], categoryKeywords[i], () -> {
          settingsFocus = q;
          go("settings:" + categoryNames[index]);
        });
      }
    };
    find.addTextChangedListener(
      new TextWatcher() {
        public void beforeTextChanged(CharSequence s, int a, int c, int d) {}

        public void onTextChanged(CharSequence s, int a, int b, int c) {
          fill.run();
        }

        public void afterTextChanged(Editable e) {}
      }
    );
    fill.run();
  }

  private void filterSettingsCategory(LinearLayout l, String category) {
    String group = "";
    List<View> remove = new ArrayList<>();
    for (int i = 0; i < l.getChildCount(); i++) {
      View v = l.getChildAt(i);
      if (
        v instanceof TextView &&
        ((TextView) v)
          .getText()
          .toString()
          .equals(((TextView) v).getText().toString().toUpperCase(Locale.ROOT))
      ) group = ((TextView) v).getText().toString();
      boolean keep =
        group.isEmpty() ||
        (category.equals("Appearance") &&
          (group.equals("APPEARANCE") || group.equals("WALLPAPER & COLORS"))) ||
        ((category.equals("Home Screen") || category.equals("App Library")) &&
          (group.equals("APPLICATION CUSTOMIZATION") ||
            group.equals("HOME SCREEN"))) ||
        (category.equals("Navigation and Gestures") &&
          group.equals("NAVIGATION")) ||
        (category.equals("Control Center") && group.equals("CONTROL CENTER")) ||
        (category.equals("Recent Apps") && group.equals("RECENT APPS")) ||
        (category.equals("Notifications") && group.equals("NOTIFICATIONS")) ||
        (category.equals("Keyboard") && group.equals("KEYBOARD")) ||
        (category.equals("Performance and Optimization") &&
          (group.equals("PERFORMANCE") ||
            group.equals("PERFORMANCE DASHBOARD"))) ||
        ((category.equals("Updates and System") ||
          category.equals("Notifications") ||
          category.equals("Help and About")) &&
          group.equals("SYSTEM & MAINTENANCE"));
      if (!keep) remove.add(v);
    }
    for (View v : remove) {
      untrack(v);
      l.removeView(v);
    }
    TextView categoryTitle = title(category, 23);
    l.addView(categoryTitle, 0, lp(-1, dp(54)));
    if (!settingsFocus.isEmpty()) {
      String query = settingsFocus;
      settingsFocus = "";
      l.post(() -> {
        for (int i = 0; i < l.getChildCount(); i++) {
          View v = l.getChildAt(i);
          if (viewText(v).toLowerCase(Locale.ROOT).contains(query)) {
            pageScroll.smoothScrollTo(0, v.getTop());
            v.setFocusableInTouchMode(true);
            v.requestFocus();
            break;
          }
        }
      });
    }
  }

  private String viewText(View v) {
    if (v instanceof TextView) return ((TextView) v).getText().toString();
    StringBuilder b = new StringBuilder();
    if (v instanceof ViewGroup) for (
      int i = 0;
      i < ((ViewGroup) v).getChildCount();
      i++
    ) b.append(viewText(((ViewGroup) v).getChildAt(i))).append(' ');
    return b.toString();
  }

  private void settingToggle(
    LinearLayout parent,
    String name,
    String detail,
    String key,
    boolean defaultValue,
    boolean live
  ) {
    LinearLayout c = card(parent);
    LinearLayout row = horizontal();
    LinearLayout labels = vertical();
    add(labels, title(name, 15), -2);
    TextView desc = text(detail, 12, muted);
    desc.setPadding(0, dp(3), dp(8), 0);
    add(labels, desc, -2);
    row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    Switch toggle = new Switch(this);
    toggle.setContentDescription(name);
    toggle.setChecked(prefs.bool(key, defaultValue));
    toggle.setMinimumHeight(dp(48));
    toggle.setThumbTintList(
      new ColorStateList(
        new int[][] {
          new int[] { android.R.attr.state_checked },
          new int[] {},
        },
        new int[] { accent, muted }
      )
    );
    row.addView(toggle, lp(dp(56), dp(48)));
    add(c, row, -2);
    toggle.setOnCheckedChangeListener((view, checked) -> {
      prefs.put(key, checked);
      if (key.equals("gesture")) {
        root.removeView(nav);
        bottom();
        applyInsets();
      }
      if (key.equals("auto_updates")) UpdateJob.schedule(this);
      if (key.equals("feature_notifications")) {
        if (!checked) {
          NotificationBridge.release();
          toast("Notification mirroring disabled");
        } else if (!NotificationBridge.granted(this)) notificationAccess();
        else NotificationBridge.requestRebind(
          new ComponentName(this, NotificationBridge.class)
        );
      }
      if (live) applyLive();
    });
  }

  private void settingSlider(
    LinearLayout parent,
    String name,
    String key,
    int min,
    int max,
    int value,
    boolean live
  ) {
    LinearLayout c = card(parent);
    sliderControl(c, name, min, max, prefs.num(key, value), number -> {
      prefs.put(key, number);
      if (
        key.equals("indicator_size") &&
        prefs.bool("gesture", true) &&
        nav != null
      ) {
        View line = ((FrameLayout) nav.getChildAt(1)).getChildAt(0);
        ViewGroup.LayoutParams params = line.getLayoutParams();
        params.width = dp(
          Math.min(number, Math.max(48, (widthDp() - 24) / 3 - 8))
        );
        line.setLayoutParams(params);
      }
      if (live) applyLive();
    });
  }

  private void choice(
    LinearLayout parent,
    String name,
    String key,
    String[] values,
    String[] labels,
    boolean live
  ) {
    LinearLayout c = card(parent);
    add(c, title(name, 16), -2);
    String fallback = values[0];
    if (key.equals("performance")) fallback = "auto";
    else if (key.equals("blur_quality")) fallback = "medium";
    else if (
      key.equals("animation_quality") || key.equals("gesture_quality")
    ) fallback = "standard";
    else if (
      key.equals("glass_quality") || key.equals("gradient_quality")
    ) fallback = "high";
    else if (key.equals("shadow_quality")) fallback = "low";
    final String defaultChoice = fallback;
    int current = Arrays.asList(values).indexOf(prefs.str(key, defaultChoice));
    TextView selected = button(labels[Math.max(0, current)] + "   ⌄", () -> {});
    selected.setContentDescription(name + " selection");
    selected.setGravity(Gravity.CENTER_VERTICAL);
    space(c, 5);
    add(c, selected, dp(48));
    selected.setOnClickListener(v ->
      new AlertDialog.Builder(this)
        .setTitle(name)
        .setSingleChoiceItems(
          labels,
          Math.max(
            0,
            Arrays.asList(values).indexOf(prefs.str(key, defaultChoice))
          ),
          (d, which) -> {
            prefs.put(key, values[which]);
            if (key.equals("theme")) prefs.put("accent", 0);
            selected.setText(labels[which] + "   ⌄");
            d.dismiss();
            if (live) applyLive();
            if (key.equals("layout")) showLayoutPreview("Library layout");
            else if (key.equals("home_layout")) showLayoutPreview(
              "Home layout"
            );
            else if (key.equals("recent_layout")) showLayoutPreview(
              "Recent Apps layout"
            );
          }
        )
        .setNegativeButton("Cancel", null)
        .show()
    );
  }

  private String profileDetails() {
    return (
      "Selected: " +
      profile.selected +
      " · effective: " +
      profile.label() +
      "\nCache: " +
      profile.cacheKb() +
      " KiB · wallpaper edge: " +
      profile.wallpaperEdge() +
      "px\nBlur supported: " +
      profile.device.blur +
      " · low RAM: " +
      profile.device.lowRam +
      "\nSafety reductions are temporary; your preferences stay saved."
    );
  }

  private boolean liveScheduled;

  private void applyLive() {
    if (liveScheduled) return;
    liveScheduled = true;
    ui.postDelayed(() -> {
      liveScheduled = false;
      if (alive && root != null) applyLiveNow();
    }, 16);
  }

  private void applyLiveNow() {
    int previousAccent = accent,
      previousForeground = foreground;
    colors();
    if (profileInformation != null) profileInformation.setText(
      profileDetails()
    );
    applyWall();
    for (Map.Entry<View, Integer> item : surfaces.entrySet()) {
      item
        .getKey()
        .setBackground(
          item.getValue() < 0
            ? Glass.panel(0xff0464a2, accent, dp(20), 100, 90, true)
            : panel(item.getValue())
        );
      item.getKey().setElevation(dp(profile.shadowDp()));
    }
    for (Map.Entry<TextView, Integer> item : tones.entrySet())
      if (item.getValue() != 3) item
        .getKey()
        .setTextColor(
          item.getValue() == 0
            ? foreground
            : item.getValue() == 1
              ? muted
              : accent
        );
    if (
      previousAccent != accent || previousForeground != foreground
    ) retintControls(root);
    if (previousForeground != foreground) applyInsets();
    if (nav != null && prefs.bool("gesture", true)) {
      View line = ((FrameLayout) nav.getChildAt(1)).getChildAt(0);
      if (line != null && line.getBackground() instanceof GradientDrawable) (
        (GradientDrawable) line.getBackground()
      ).setColor(foreground);
    }
    if (wallpaperPreview != null) wallpaperPreview.setBackground(
      new Glass.Wall(
        base,
        accent,
        prefs.bool("custom_wall", false) ? wallImage : null,
        prefs.bool("wall_fit", false),
        prefs.bool("wall_tint", false) ? 50 : 0,
        prefs.num("wall_opacity", 100),
        true
      )
    );
    root.invalidate();
  }

  private void retintControls(View view) {
    if (view instanceof SeekBar) {
      SeekBar bar = (SeekBar) view;
      bar.setProgressTintList(ColorStateList.valueOf(accent));
      bar.setProgressBackgroundTintList(
        ColorStateList.valueOf(Glass.alpha(accent, 45))
      );
      if (bar.getThumb() instanceof GradientDrawable) (
        (GradientDrawable) bar.getThumb()
      ).setColor(accent);
    } else if (view instanceof Switch) {
      Switch toggle = (Switch) view;
      int[][] states = {
        new int[] { android.R.attr.state_checked },
        new int[] {},
      };
      toggle.setThumbTintList(
        new ColorStateList(states, new int[] { accent, muted })
      );
      toggle.setTrackTintList(
        new ColorStateList(states, new int[] {
          Glass.alpha(accent, 110),
          Glass.alpha(muted, 65),
        })
      );
    } else if (
      view instanceof ImageView && "foreground_icon".equals(view.getTag())
    ) {
      ((ImageView) view).setImageTintList(ColorStateList.valueOf(foreground));
    } else if (
      view instanceof ImageView && "accent_icon".equals(view.getTag())
    ) {
      ((ImageView) view).setImageTintList(ColorStateList.valueOf(accent));
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) retintControls(
        group.getChildAt(i)
      );
    }
  }

  private void accentPicker() {
    final int original = prefs.num("accent", 0);
    final int[] selected = { accent };
    final boolean[] applied = { false },
      updating = { false };
    LinearLayout content = vertical();
    content.setPadding(dp(20), dp(10), dp(20), dp(10));
    EditText hex = new EditText(this);
    hex.setContentDescription("Accent color hexadecimal value");
    hex.setSingleLine(true);
    hex.setText(String.format(Locale.US, "#%06X", accent & 0xffffff));
    TextView sample = title("Selected color", 16);
    sample.setPadding(dp(12), dp(12), dp(12), dp(12));
    java.util.function.IntConsumer preview = color -> {
      selected[0] = color;
      sample.setBackgroundColor(color);
      sample.setTextColor(
        Color.luminance(color) > .45 ? Color.BLACK : Color.WHITE
      );
      if (!updating[0]) {
        updating[0] = true;
        hex.setText(String.format(Locale.US, "#%06X", color & 0xffffff));
        updating[0] = false;
      }
      prefs.put("accent", color);
      applyLive();
    };
    ColorSquare square = new ColorSquare(this, accent, preview);
    add(content, square, dp(180));
    sliderControl(content, "Hue", 0, 359, (int) square.hsv[0], v ->
      square.hue(v)
    );
    add(content, sample, dp(48));
    add(content, hex, dp(48));
    hex.addTextChangedListener(
      new TextWatcher() {
        public void beforeTextChanged(CharSequence s, int a, int c, int d) {}

        public void onTextChanged(CharSequence s, int a, int b, int c) {
          if (updating[0]) return;
          String value = s.toString();
          if (value.matches("#[0-9a-fA-F]{6}")) {
            updating[0] = true;
            int color = Color.parseColor(value);
            square.color(color);
            preview.accept(color);
            updating[0] = false;
          }
        }

        public void afterTextChanged(Editable e) {}
      }
    );
    LinearLayout presets = horizontal();
    for (int color : new int[] {
      0xff00dcff, 0xff18e2aa, 0xffa78bfa, 0xffffb43b, 0xffee6ba8,
    }) {
      TextView swatch = button("●", () -> {
        square.color(color);
        preview.accept(color);
      });
      swatch.setTextColor(color);
      swatch.setContentDescription(
        String.format(Locale.US, "Select color #%06X", color & 0xffffff)
      );
      presets.addView(swatch, new LinearLayout.LayoutParams(0, dp(48), 1));
    }
    add(content, presets, -2);
    for (String recent : prefs.list("recent_colors"))
      try {
        int color = Color.parseColor(recent);
        add(
          content,
          button(recent, () -> {
            square.color(color);
            preview.accept(color);
          }),
          dp(40)
        );
      } catch (IllegalArgumentException ignored) {}
    ScrollView colorScroll = new ScrollView(this);
    colorScroll.addView(content);
    AlertDialog dialog = new AlertDialog.Builder(this)
      .setTitle("Accent color")
      .setView(colorScroll)
      .setNegativeButton("Cancel", null)
      .setNeutralButton("Reset", (d, w) -> {
        applied[0] = true;
        prefs.put("accent", 0);
        applyLive();
      })
      .setPositiveButton("Apply", (d, w) -> {
        applied[0] = true;
        prefs.put("accent", selected[0]);
        List<String> recent = prefs.list("recent_colors");
        String value = String.format(
          Locale.US,
          "#%06X",
          selected[0] & 0xffffff
        );
        recent.remove(value);
        recent.add(0, value);
        prefs.list(
          "recent_colors",
          recent.subList(0, Math.min(4, recent.size()))
        );
        applyLive();
      })
      .create();
    dialog.setOnDismissListener(d -> {
      if (!applied[0]) {
        prefs.put("accent", original);
        applyLive();
      }
    });
    dialog.show();
  }

  private void pickWallpaper() {
    Intent intent;
    if (Build.VERSION.SDK_INT >= 33) intent = new Intent(
      MediaStoreAction()
    ).setType("image/*");
    else intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
      .addCategory(Intent.CATEGORY_OPENABLE)
      .setType("image/*");
    try {
      startActivityForResult(intent, WALL_PICK);
    } catch (ActivityNotFoundException e) {
      try {
        startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*"),
          WALL_PICK
        );
      } catch (ActivityNotFoundException ignored) {
        toast("No image picker is installed");
      }
    }
  }

  private String MediaStoreAction() {
    return "android.provider.action.PICK_IMAGES";
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (
      (request == 210 || request == 211) &&
      result == RESULT_OK &&
      data != null &&
      data.getData() != null
    ) {
      Uri uri = data.getData();
      worker.execute(() -> {
        try {
          if (request == 210) {
            try (
              java.io.OutputStream out = getContentResolver().openOutputStream(
                uri
              )
            ) {
              if (out == null) throw new java.io.IOException(
                "No output stream"
              );
              out.write(
                prefs.backup().getBytes(java.nio.charset.StandardCharsets.UTF_8)
              );
            }
          } else {
            try (
              java.io.InputStream in = getContentResolver().openInputStream(
                uri
              );
              java.io.ByteArrayOutputStream out =
                new java.io.ByteArrayOutputStream()
            ) {
              if (in == null) throw new java.io.IOException("No input stream");
              byte[] b = new byte[4096];
              int n;
              while ((n = in.read(b)) != -1) {
                out.write(b, 0, n);
                if (out.size() > 1024 * 1024) throw new java.io.IOException(
                  "Backup too large"
                );
              }
              prefs.restore(out.toString("UTF-8"));
              if (
                !new java.io.File(getFilesDir(), "wallpaper-v1.webp").exists()
              ) prefs.put("custom_wall", false);
            }
          }
          ui.post(() -> {
            if (alive) {
              toast(request == 210 ? "Settings exported" : "Settings restored");
              if (request == 211) redraw();
            }
          });
        } catch (Exception e) {
          ui.post(() -> {
            if (alive) toast("Backup operation failed: " + e.getMessage());
          });
        }
      });
      return;
    }

    if (
      request == WALL_PICK &&
      result == RESULT_OK &&
      data != null &&
      data.getData() != null
    ) {
      Uri uri = data.getData();
      worker.execute(() -> {
        try {
          wallpaper.importImage(uri);
          Bitmap image = wallpaper.load(profile.wallpaperEdge());
          if (image == null) throw new java.io.IOException(
            "Image could not be decoded"
          );
          ui.post(() -> {
            if (!alive) return;
            wallImage = image;
            prefs.put("custom_wall", true);
            applyLive();
            toast("Wallpaper saved");
          });
        } catch (Exception | OutOfMemoryError e) {
          ui.post(() -> {
            if (alive) toast(
              "Unable to load photo. Your previous wallpaper is kept."
            );
          });
        }
      });
    }
  }

  private void chooseHome() {
    if (Build.VERSION.SDK_INT >= 29) {
      RoleManager roles = (RoleManager) getSystemService(ROLE_SERVICE);
      if (
        roles != null &&
        roles.isRoleAvailable(RoleManager.ROLE_HOME) &&
        !roles.isRoleHeld(RoleManager.ROLE_HOME)
      ) {
        try {
          startActivityForResult(
            roles.createRequestRoleIntent(RoleManager.ROLE_HOME),
            HOME_ROLE
          );
          return;
        } catch (RuntimeException ignored) {}
      }
    }
    open(new Intent(Settings.ACTION_HOME_SETTINGS));
  }

  private String installedVersion() {
    try {
      return getPackageManager()
        .getPackageInfo(getPackageName(), 0)
        .versionName;
    } catch (android.content.pm.PackageManager.NameNotFoundException e) {
      return "1.1";
    }
  }

  private android.net.ConnectivityManager.NetworkCallback updateNetwork;

  private void automaticUpdates() {
    ConnectivityManager connection = (ConnectivityManager) getSystemService(
      CONNECTIVITY_SERVICE
    );
    if (
      connection == null ||
      connection.getActiveNetwork() == null ||
      new Compatibility(this).batterySaver
    ) return;

    if (!prefs.bool("auto_updates", true)) return;
    long last = 0;
    try {
      last = Long.parseLong(prefs.str("update_checked", "0"));
    } catch (NumberFormatException ignored) {}
    if (System.currentTimeMillis() - last < 6 * 60 * 60 * 1000L) return;
    prefs.put("update_checked", Long.toString(System.currentTimeMillis()));
    networkWorker.execute(() -> {
      try {
        String result = UpdateRepository.check(getApplicationContext(), null);
        prefs.put("update_result", result);
        ui.post(() -> {
          if (
            alive && resumed && prefs.bool("update_installable", false)
          ) toast(
            "A compatible EaglePort update is ready in Updates and System"
          );
        });
      } catch (Exception e) {
        prefs.put(
          "update_result",
          "Update check unavailable: " + e.getMessage()
        );
      }
    });
  }

  private void checkUpdates() {
    ProgressDialog progress = new ProgressDialog(this);
    progress.setTitle("Official APK update");
    progress.setMessage(
      "Checking repository distribution and APK compatibility…"
    );
    progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
    progress.setMax(100);
    progress.setCancelable(false);
    progress.show();
    networkWorker.execute(() -> {
      String result;
      try {
        result = UpdateRepository.check(getApplicationContext(), value ->
          ui.post(() -> {
            if (alive) progress.setProgress(value);
          })
        );
      } catch (Exception e) {
        result = "Update check failed: " + e.getMessage();
        prefs.put("update_installable", false);
      }
      final String message = result;
      prefs.put("update_result", result);
      prefs.put("update_checked", Long.toString(System.currentTimeMillis()));
      ui.post(() -> {
        if (!alive) return;
        progress.dismiss();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
          .setTitle("EaglePort updates")
          .setMessage(
            message +
              "\n\nDistribution: official repository APK. No separate release notes are published."
          )
          .setNegativeButton("Close", null)
          .setNeutralButton("Official repository", (d, w) ->
            open(
              new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateRepository.PAGE))
            )
          );
        if (prefs.bool("update_installable", false)) dialog.setPositiveButton(
          "Install update",
          (d, w) -> installUpdate()
        );
        dialog.show();
      });
    });
  }

  private void installUpdate() {
    if (!getPackageManager().canRequestPackageInstalls()) {
      open(
        new Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:" + getPackageName())
        )
      );
      toast(
        "Allow this source in Android, then return and check the update again"
      );
      return;
    }
    try {
      String status = UpdateRepository.inspect(
        this,
        new java.io.File(getCacheDir(), "official-update.apk")
      );
      if (!prefs.bool("update_installable", false)) {
        toast(status);
        return;
      }
      open(
        new Intent(Intent.ACTION_VIEW)
          .setDataAndType(
            Uri.parse(
              "content://" + getPackageName() + ".updates/official-update.apk"
            ),
            "application/vnd.android.package-archive"
          )
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      );
    } catch (Exception e) {
      toast("Update validation failed: " + e.getMessage());
    }
  }

  private void welcome() {
    LinearLayout l = scroll();
    ImageView eagle = new ImageView(this);
    eagle.setImageResource(R.drawable.eagle_approved);
    eagle.setContentDescription("EaglePort eagle");
    LinearLayout.LayoutParams logo = lp(dp(90), dp(86));
    logo.gravity = Gravity.CENTER;
    l.addView(eagle, logo);
    space(l, 12);
    TextView steps = accentText(
      "WELCOME  /  " + (welcomeStep + 1) + " OF 8",
      11
    );
    steps.setGravity(Gravity.CENTER);
    add(l, steps, dp(28));
    switch (welcomeStep) {
      case 0:
        heading(l, "OCEAN GLASS", "Welcome to EaglePort OS");
        add(
          l,
          text(
            "A warm welcome from Ntirenganya Janvier and Mugisha Is'haq. Make your phone your" +
              " own.",
            17,
            foreground
          ),
          -2
        );
        space(l, 20);
        LinearLayout intro = card(l);
        add(intro, title("A little more you", 22), -2);
        space(intro, 10);
        add(
          intro,
          text(
            "Your applications, your colors, your own wallpaper. Explore a glass-inspired Home" +
              " built around simple gestures.",
            15,
            muted
          ),
          -2
        );
        space(intro, 12);
        add(intro, new GestureDiagram(this, "↑", false, accent), dp(150));
        break;
      case 1:
        heading(l, "FIND YOUR WAY", "Your launcher gestures");
        add(
          l,
          text(
            "Swipe down from the top for Control Center. Phone Status leads to Launcher Settings. Swipe right on Phone Status, Settings or Notifications to go Back.",
            14,
            muted
          ),
          -2
        );
        String[] directions = { "←", "→", "↑", "↑", "↑", "↑" };
        String[] titles = {
          "Phone Status",
          "Notifications",
          "App Library",
          "Go Back",
          "Go Home",
          "Recent Apps",
        };
        String[] captions = {
          "Swipe left on Home",
          "Swipe right on Home",
          "Swipe up on Home",
          "Swipe up from bottom-left",
          "Swipe up from bottom-center",
          "Swipe up from bottom-right",
        };
        for (int i = 0; i < 6; i += 2) {
          LinearLayout row = horizontal();
          for (int j = i; j < i + 2; j++) {
            LinearLayout lesson = vertical();
            lesson.setPadding(dp(10), dp(10), dp(10), dp(10));
            decorate(lesson, 20);
            add(
              lesson,
              new GestureDiagram(
                this,
                directions[j],
                j >= 3,
                accent,
                j >= 3 ? j - 3 : 1
              ),
              dp(112)
            );
            add(lesson, title(titles[j], 14), dp(30));
            add(lesson, text(captions[j], 12, muted), dp(48));
            row.addView(lesson, new LinearLayout.LayoutParams(0, -2, 1));
            if (j == i) gap(row, 10);
          }
          add(l, row, -2);
          space(l, 10);
        }
        break;
      case 2:
        heading(l, "MAKE IT YOURS", "Choose your atmosphere");
        choice(
          l,
          "Theme",
          "theme",
          new String[] { "ocean", "emerald", "violet", "midnight", "sunset" },
          new String[] {
            "Ocean Glass",
            "Emerald Glass",
            "Aurora Violet",
            "Midnight",
            "Sunset Glow",
          },
          true
        );
        action(
          l,
          "Use your own photo",
          "Select a wallpaper with Android",
          this::pickWallpaper
        );
        break;
      case 3:
        heading(l, "MADE FOR YOUR PHONE", "Find your balance");
        ActivityManager manager = (ActivityManager) getSystemService(
          ACTIVITY_SERVICE
        );
        add(
          l,
          text(
            manager != null && manager.isLowRamDevice()
              ? "Android identifies this as a low-RAM device. Automatic Optimization selects Maximum Performance for this phone."
              : "Automatic Optimization balances effects with this phone's capabilities. Memory, battery and thermal limits can temporarily reduce detail.",
            15,
            muted
          ),
          -2
        );
        space(l, 14);
        choice(
          l,
          "Performance",
          "performance",
          Compatibility.profiles(),
          Compatibility.labels(),
          true
        );
        break;
      case 4:
        heading(l, "OPTIONAL", "Notifications, together");
        add(
          l,
          text(
            "Display active notifications and supported media controls in EaglePort. Content" +
              " stays on your phone. Android asks for your permission, and you can turn" +
              " this off at any time.",
            16,
            muted
          ),
          -2
        );
        space(l, 20);
        add(
          l,
          primary("Choose notification access", this::notificationAccess),
          -2
        );
        break;
      case 5:
        heading(l, "OPTIONAL", "Keep Android security");
        add(
          l,
          text(
            "Use Android's screen lock, fingerprint or other device security. EaglePort never" +
              " asks for or stores your device password.",
            16,
            muted
          ),
          -2
        );
        space(l, 20);
        add(
          l,
          primary("Open Android security", () ->
            open(new Intent(Settings.ACTION_SECURITY_SETTINGS))
          ),
          -2
        );
        break;
      case 6:
        heading(l, "YOUR NEW HOME", "Set your default launcher");
        add(
          l,
          text(
            "Choose EaglePort in Android's Home app selector. You can return to your previous" +
              " launcher through Android Settings at any time.",
            16,
            muted
          ),
          -2
        );
        space(l, 20);
        add(l, primary("Choose Home app", this::chooseHome), -2);
        break;
      default:
        heading(l, "ALL SET", "Make yourself at Home");
        add(
          l,
          text(
            "Your choices are saved. Revisit this guide anytime from Launcher Settings →" +
              " Welcome & Gesture Guide.",
            17,
            muted
          ),
          -2
        );
        space(l, 20);
        add(l, new GestureDiagram(this, "↑", true, accent), dp(160));
    }
    space(l, 24);
    add(
      l,
      primary(welcomeStep == 7 ? "Get Started   →" : "Continue   →", () -> {
        if (welcomeStep < 7) {
          welcomeStep++;
          scrollPositions.put("welcome", 0);
          render("welcome");
        } else finishWelcome();
      }),
      dp(52)
    );
    space(l, 10);
    add(
      l,
      button(
        firstWelcome ? "Skip setup for now" : "Return to Launcher Settings",
        this::finishWelcome
      ),
      dp(48)
    );
  }

  private void finishWelcome() {
    prefs.put("onboarded", true);
    if (firstWelcome) {
      firstWelcome = false;
      go("home");
    } else onBackPressed();
  }

  private void recovery() {
    LinearLayout l = scroll();
    heading(l, "EAGLEGUARD", "Recovery");
    action(
      l,
      "Use Lite appearance",
      "Keep shortcuts and saved photo; disable custom wallpaper and expensive effects",
      () -> {
        prefs.safeMode();
        go("home");
      }
    );
    action(
      l,
      "Reload applications",
      "Refresh installed apps without deleting preferences",
      () -> {
        loaded = false;
        scanApps();
        toast("Refreshing installed applications");
      }
    );
    action(
      l,
      "Choose Android Home",
      "Select your previous launcher or EaglePort",
      this::chooseHome
    );
    action(
      l,
      "Android app settings",
      "Manage permissions and storage in Android",
      () ->
        open(
          new Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + getPackageName())
          )
        )
    );
  }

  private void lockPreview() {
    LinearLayout l = scroll();
    heading(l, "DESIGN PREVIEW", "Watch-style lock face");
    add(
      l,
      text(
        "Android Keyguard provides your actual device lock. This screen previews the" +
          " watch-inspired design.",
        14,
        muted
      ),
      -2
    );
    space(l, 28);
    LinearLayout face = card(l);
    face.setGravity(Gravity.CENTER);
    clock = text("", 55, foreground);
    clock.setGravity(Gravity.CENTER);
    add(face, clock, dp(100));
    date = text("", 14, muted);
    date.setGravity(Gravity.CENTER);
    add(face, date, dp(50));
    face.addView(
      new Glass.BatteryRing(
        this,
        batteryPercent(battery()),
        accent,
        foreground
      ),
      lp(dp(180), dp(180))
    );
    space(l, 20);
    add(
      l,
      primary("Configure Android screen lock", () ->
        open(new Intent(Settings.ACTION_SECURITY_SETTINGS))
      ),
      -2
    );
  }

  private void open(Intent intent, int request) {
    try {
      startActivityForResult(intent, request);
    } catch (RuntimeException e) {
      toast("Android cannot open this document action");
    }
  }

  private void open(Intent intent) {
    try {
      startActivity(intent);
    } catch (RuntimeException e) {
      toast("This Android control is unavailable on your device");
    }
  }

  private void toast(String message) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }
}
