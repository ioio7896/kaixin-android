package com.example.offlineime;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** On-device regression suite. Injects real touch events into the installed IME. */
public final class FrontendStabilityInstrumentation extends Instrumentation {
    private static final class LearningServiceFixture extends OfflineImeService {
        void attachForTest(Context context) { attachBaseContext(context); }
    }
    private Activity host;
    private EditText field;
    private UiAutomation ui;
    private File out;
    private String phase;
    private String onlyCase;
    private String hotInputFilter;
    private String requestedGroup;
    private final JSONArray results = new JSONArray();
    private int failures;
    private int actions;
    private int rotationReactivations;
    private SharedPreferences preferences;
    private SharedPreferences keyboardPreferences;
    private Map<String, ?> saved;
    private Map<String, ?> savedKeyboardState;
    private Map<String, ?> baseline;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        phase = args == null ? "run" : args.getString("phase", "run");
        onlyCase = args == null ? null : args.getString("only");
        hotInputFilter = args == null ? null : args.getString("hotInput");
        requestedGroup = args == null ? "all" : args.getString("group", "all");
        start();
    }

    @Override public void onStart() {
        Bundle summary = new Bundle();
        try {
            ui = getUiAutomation();
            AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
            // Starting instrumentation force-stops the target; Android may select
            // its fallback IME. Explicitly bind the tested IME before any touch.
            shell("ime enable com.example.offlineime/.OfflineImeService");
            shell("ime set com.example.offlineime/.OfflineImeService");
            pause(500);
            out = new File(getTargetContext().getExternalFilesDir(null), "frontend-stability/" + phase);
            out.mkdirs();
            preferences = getTargetContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
            keyboardPreferences = getTargetContext().getSharedPreferences("keyboard_state", Context.MODE_PRIVATE);
            saved = new LinkedHashMap<>(preferences.getAll());
            savedKeyboardState = new LinkedHashMap<>(keyboardPreferences.getAll());
            preferences.edit().putString("default_layout", "qwerty").putBoolean("dark", false)
                    .putBoolean("one_hand", false).putBoolean("floating", false)
                    .putBoolean("privacy_mode", false).putBoolean("clipboard_enabled", false)
                    .putBoolean("learn_words", false).putInt("key_height", 360).commit();
            baseline = new LinkedHashMap<>(preferences.getAll());

            test("28_keyboard_region_stays_fixed", () -> {
                preferences.edit().putString("default_layout", "qwerty").putBoolean("toolbar", true)
                        .putBoolean("full_pinyin", true).putBoolean("short_pinyin", true)
                        .putBoolean("learn_words", false).putBoolean("one_hand", false).putBoolean("floating", false).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                Rect idle = bounds("q"), bottom = bounds("空格");
                screenshot("geometry-idle");
                for (char key : "nihao".toCharArray()) {
                    tap(String.valueOf(key)); Rect now = bounds("q");
                    require(Math.abs(now.top - idle.top) <= 2 && Math.abs(now.height() - idle.height()) <= 2,
                            "Key row moved during input: " + idle + " -> " + now);
                }
                await("你好"); Rect ready = bounds("q");
                require(Math.abs(ready.top - idle.top) <= 2 && Math.abs(ready.height() - idle.height()) <= 2, "Candidate completion resized key row");
                require(bounds("空格").equals(bottom), "Bottom key row moved"); screenshot("geometry-candidates-ready");
                click("展开候选词"); click("返回"); await("q");
                require(bounds("q").equals(idle), "Candidate page return changed key geometry");
                for (int i = 0; i < 5; i++) tap("退格删除");
                require(bounds("q").equals(idle), "Empty composition changed key geometry");
                click("剪贴板"); await("返回键盘"); click("返回键盘"); await("q");
                require(bounds("q").equals(idle), "Clipboard return changed key geometry");
                preferences.edit().putBoolean("toolbar", false).commit(); fresh(InputType.TYPE_CLASS_TEXT);
                Rect hiddenToolbar = bounds("q");
                for (char key : "nihao".toCharArray()) tap(String.valueOf(key));
                await("你好"); require(bounds("q").equals(hiddenToolbar), "Hidden toolbar resized keys on input");
                screenshot("geometry-toolbar-disabled"); preferences.edit().putBoolean("toolbar", true).commit();
            });
            test("24_clipboard_cards_and_toolbar_duplicates", () -> {
                ClipboardHistoryStore store = new ClipboardHistoryStore(getTargetContext());
                java.util.List<ClipboardHistoryStore.Entry> original = store.snapshot();
                try {
                    SharedPreferences.Editor editor = preferences.edit().putBoolean("clipboard_enabled", true)
                            .putBoolean("toolbar", true).putBoolean("clipboard_capture_while_typing", false)
                            .remove("key_height");
                    String[] duplicates = {"😊", "剪贴板", "键盘布局", "剪贴板", "手写", "😊", ""};
                    for (int i = 0; i < duplicates.length; i++) editor.putString("toolbar_item_" + i, duplicates[i]);
                    editor.commit();
                    fresh(InputType.TYPE_CLASS_TEXT);
                    runOnMainSync(() -> ((android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE)).clearPrimaryClip());
                    store.clear();
                    store.add("会议记录\n第一行：确认需求\n第二行：完成布局\n第三行：检查交互");
                    store.add("常用地址：上海市示例路一号");
                    require(countNodes("😊") == 1 && countNodes("剪贴板") == 1, "Legacy toolbar duplicates still visible");
                    Rect layoutBefore = bounds("键盘布局");
                    click("剪贴板"); await("返回键盘");
                    require(bounds("键盘布局").equals(layoutBefore), "Layout entry moved when opening clipboard");
                    require(!has("字") && !has("ABC"), "Old keyboard switch footer remains");
                    screenshot("clipboard-cards");
                    click("粘贴剪贴板内容：常用地址：上海市示例路一号");
                    require(text().equals("常用地址：上海市示例路一号"), "Card did not paste intact");
                    click("剪贴板"); await("返回键盘");
                    click("剪贴板内容操作：常用地址：上海市示例路一号"); clickDialog("固定");
                    click("固定"); await("粘贴剪贴板内容：常用地址：上海市示例路一号，已固定");
                    require(!hasPrefix("粘贴剪贴板内容：会议记录"), "Pinned filter shows recent content");
                    screenshot("clipboard-pinned");
                    click("全部"); click("清空"); await("确定清空"); click("确定清空");
                    await("暂无剪贴板内容"); screenshot("clipboard-empty");
                    click("撤销清空"); await("粘贴剪贴板内容：常用地址：上海市示例路一号，已固定");
                    click("剪贴板内容操作：常用地址：上海市示例路一号"); clickDialog("删除");
                    require(!hasPrefix("粘贴剪贴板内容：常用地址"), "Delete left the card visible");
                    click("清空"); click("确定清空"); click("返回键盘"); await("q"); pause(10500);
                    click("剪贴板"); await("暂无剪贴板内容");
                    require(!waitNode("清空", false).isEnabled(), "Empty history clear action is enabled");
                    click("搜索"); clickDialog("取消"); await("返回键盘");
                    click("返回键盘"); await("q");
                    screenshot("toolbar-deduplicated");
                } finally {
                    try {
                        store.releaseMemory();
                        store.clear(); store.restore(original);
                    } finally {
                        store.close();
                    }
                }
            });
            test("23_custom_toolbar_and_dismiss", () -> {
                String[] entries = {"😊", "剪贴板", "键盘布局", "手写", "工具", "设置", "符号"};
                SharedPreferences.Editor editor = preferences.edit().remove("key_height")
                        .remove("key_radius").putBoolean("toolbar", true);
                for (int i = 0; i < entries.length; i++) editor.putString("toolbar_item_" + i, entries[i]);
                editor.commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                Rect last = null;
                for (String entry : entries) {
                    Rect current = bounds(entry);
                    require(current.width() > 0, "Toolbar control collapsed: " + entry);
                    if (last != null) require(current.left >= last.right, "Toolbar controls overlap: " + entry);
                    last = current;
                }
                require(bounds("收起键盘").left >= last.right, "Dismiss is not rightmost");
                screenshot("toolbar-seven");
                choose("中文 9键"); awaitKey("ABC"); screenshot("beautified-nine");
                click("工具"); await("复制"); click("工具"); awaitKey("ABC");
                choose("中文 26键"); awaitKey("q");
                click("收起键盘"); pause(500);
                require(!hasKey("q") && !has("收起键盘"), "Dismiss did not hide keyboard");
                editor = preferences.edit();
                for (int i = 0; i < entries.length; i++) editor.putString("toolbar_item_" + i, "");
                editor.commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                require(has("收起键盘") && !has("键盘布局") && !has("😊"), "Empty slots were restored unexpectedly");
                screenshot("toolbar-empty");
                editor = preferences.edit();
                for (int i = 0; i < entries.length; i++) editor.remove("toolbar_item_" + i);
                editor.commit();
            });
            test("51_emoji_worker_and_search", () -> {
                SharedPreferences prefs = getTargetContext().getSharedPreferences("emoji", Context.MODE_PRIVATE);
                EmojiWork.Request request = new EmojiWork.Request();
                CountDownLatch done = new CountDownLatch(1);
                java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
                AtomicReference<String> result = new AtomicReference<>();
                runOnMainSync(() -> {
                    request.submit(() -> "stale", value -> {
                        result.set("stale"); done.countDown(); return kotlin.Unit.INSTANCE;
                    });
                    request.submit(() -> {
                        if (attempts.incrementAndGet() == 1) throw new IllegalStateException("transient");
                        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return "blocked UI";
                        EmojiLayouts pages = new EmojiLayouts(getTargetContext(), prefs);
                        EmojiLayouts.Key key = new EmojiLayouts.Key("笑脸", 342, EmojiSize.MEDIUM, 0);
                        EmojiLayouts.Page first = pages.load(key, "", false);
                        if (first != pages.load(key, "", false)) return "layout cache miss";
                        if (first == pages.load(new EmojiLayouts.Key("笑脸", 342, EmojiSize.LARGE, 0), "", false))
                            return "stale size";
                        if (first == pages.load(new EmojiLayouts.Key("笑脸", 342, EmojiSize.MEDIUM, 1), "", false))
                            return "stale tone";
                        EmojiCatalog catalog = first.getCatalog();
                        if (!EmojiSearch.INSTANCE.find(catalog, prefs, "xiaban", false).contains("ε=ε=┌( >_<)┘"))
                            return "missing kaomoji";
                        if (!EmojiSearch.INSTANCE.find(catalog, prefs, "❤️", false).contains("❤️"))
                            return "missing emoji";
                        return "ok";
                    }, value -> {
                        result.set(value); done.countDown(); return kotlin.Unit.INSTANCE;
                    });
                });
                require(done.await(10, TimeUnit.SECONDS) && "ok".equals(result.get()) && attempts.get() == 2,
                        "Emoji retry, cache or JNI search failed: " + result.get() + " attempts=" + attempts);
            });
            test("52_emoji_size_height_and_favorite_drag", () -> {
                SharedPreferences prefs = getTargetContext().getSharedPreferences("emoji", Context.MODE_PRIVATE);
                Map<String, ?> original = prefs.getAll();
                try {
                    prefs.edit().clear().putString("favorites_v2", "[\"😀\",\"😂\",\"😊\"]").commit();
                    fresh(InputType.TYPE_CLASS_TEXT);
                    click("😊"); await("默认推荐");
                    Rect normal = bounds("展开面板高度");
                    click("展开面板高度");
                    require(bounds("恢复默认面板高度").top < normal.top - 30 * density(), "Panel did not expand");
                    click("恢复默认面板高度");
                    require(Math.abs(bounds("展开面板高度").top - normal.top) < 5 * density(), "Panel height was not restored");
                    click("表情大小"); clickDialog("小");
                    int small = bounds("😂").height();
                    click("表情大小"); clickDialog("大");
                    require(bounds("😂").height() > small, "Large tile did not grow");
                    click("收藏"); await("收藏表情"); click("拖动排序"); await("完成排序");
                    Rect source = bounds("嘿嘿"), target = bounds("😂");
                    long down = SystemClock.uptimeMillis();
                    inject(down, MotionEvent.ACTION_DOWN, source.centerX(), source.centerY());
                    pause(android.view.ViewConfiguration.getLongPressTimeout() + 300);
                    for (int step = 1; step <= 8; step++) {
                        inject(down, MotionEvent.ACTION_MOVE, source.centerX() +
                                (target.centerX() - source.centerX()) * step / 8f, target.centerY());
                        pause(40);
                    }
                    inject(down, MotionEvent.ACTION_UP, target.centerX(), target.centerY());
                    actions++; pause(550);
                    require(EmojiPreferences.favorites(prefs).equals(java.util.Arrays.asList("😂", "😀", "😊")),
                            "Drag did not persist favorite order");
                    click("完成排序"); tap("😂"); tap("😂");
                    require("😂😂".equals(text()), "Fast repeated taps moved or lost a favorite");
                    click("最近"); await("最近使用"); await("默认推荐");
                    click("返回键盘"); awaitKey("q");
                } finally {
                    restorePreferences(prefs, original);
                }
            });
            test("00_emoji_and_kaomoji", () -> {
                SharedPreferences emojiPrefs = getTargetContext().getSharedPreferences("emoji", Context.MODE_PRIVATE);
                Map<String, ?> original = emojiPrefs.getAll();
                try {
                    emojiPrefs.edit().putString("favorites_v2", "[]").commit();
                    fresh(InputType.TYPE_CLASS_TEXT); click("😊"); await("笑脸"); click("颜文字");
                    tap("(^_^)"); require("(^_^)".equals(text()), "Kaomoji not committed intact");
                    await("(^_^)"); screenshot("kaomoji");
                    touch(bounds("(^_^)"), 700, 350);
                    awaitApp("开心微笑");
                    screenshot("emoji-preview");
                    AccessibilityNodeInfo save = waitAppNode("收藏", false);
                    Rect saveBounds = new Rect();
                    save.getBoundsInScreen(saveBounds);
                    touch(saveBounds, 25, 0);
                    long untilSaved = SystemClock.uptimeMillis() + 2000;
                    while (!EmojiPreferences.favorites(emojiPrefs).contains("(^_^)") &&
                            SystemClock.uptimeMillis() < untilSaved) pause(25);
                    require(EmojiPreferences.favorites(emojiPrefs).contains("(^_^)"),
                            "Favorite was not saved at " + saveBounds + " clickable=" + save.isClickable()
                            + " menuOpen=" + appHasPrefix("开心微笑"));
                    click("收藏"); await("(^_^)");
                    tap("(^_^)"); require("(^_^)(^_^)".equals(text()), "Favorite kaomoji not committed");
                    click("最近"); await("(^_^)"); screenshot("emoji-recent");
                    click("笑脸"); await("嘿嘿"); screenshot("emoji-faces");
                    for (int i = 0; i < 32 && !has("😾"); i++) {
                        for (AccessibilityWindowInfo window : ui.getWindows()) {
                            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                                scrollContent(window.getRoot(), "android.widget.ListView");
                        }
                        pause(350);
                    }
                    await("😾"); tap("😾");
                    require(text().endsWith("😾"), "Scrolled emoji not committed");
                    click("颜文字"); await("(^_^)");
                    click("笑脸"); await("😾");
                    click("返回键盘"); awaitKey("q");
                } finally {
                    restorePreferences(emojiPrefs, original);
                }
            });
            test("01_qwerty_rapid_input", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                Map<Character, Rect> keys = letterBounds("nihaoshijie");
                for (int round = 0; round < 8; round++) {
                    clearField();
                    for (char c : "nihaoshijie".toCharArray()) touch(keys.get(c), 14, 25);
                    pause(400);
                    require("nihaoshijie".equals(text()), "Dropped/reordered letters: " + text());
                }
            });
            test("02_nine_candidates_and_geometry", () -> {
                fresh(InputType.TYPE_CLASS_TEXT); choose("中文 9键");
                Rect before = bounds("ABC");
                Rect delete = bounds("退格删除"), retry = bounds("清空尚未上屏的拼音或笔画，不删除已输入文字"), split = bounds("在当前拼音位置插入分隔符");
                require(delete.top < retry.top && retry.top < split.top, "Side controls are not in Sogou order");
                require(Math.abs(delete.height() - split.height()) <= 2, "Side control heights differ");
                Rect symbols = bounds("符号"), digits = bounds("123"), space = bounds("空格"), language = bounds("中/英"), enter = bounds("下一项");
                require(symbols.left < digits.left && digits.left < space.left
                        && space.left < language.left && language.left < enter.left, "Bottom keys are not in Sogou order");
                require(Math.abs(enter.top - space.top) <= 2 && enter.height() == space.height(), "Enter still spans upper rows");
                screenshot("sogou-nine");
                for (String key : new String[]{"MNO","GHI","GHI","ABC","MNO"}) tap(key);
                awaitSelectableCandidates();
                await("你好");
                require(has("候选词 你好") || has("首选候选词 你好"), "64426 did not expose 你好");
                Rect after = bounds("ABC");
                require(Math.abs(after.top - before.top) <= 2 && after.height() == before.height(), "Key geometry changed after candidates");
                tap("展开候选词"); awaitPrefix("中文候选词 · "); screenshot("expanded");
                tap("返回"); require(hasKey("ABC"), "Expanded candidates did not return to T9");
            });
            test("03_cross_panel_navigation", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                click("😊"); require(has("笑脸"), "Emoji did not open");
                click("返回键盘"); await("键盘布局");
                click("键盘布局"); clickPrefix("数字键盘");
                pause(500); require(has("1") && has("9") && !has("笑脸"), "Emoji state overrode numeric selection");
            });
            test("04_clipboard_opt_in_prompt_and_back", () -> {
                preferences.edit().putBoolean("clipboard_enabled", false).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                require(waitNode("剪贴板", false).performAction(AccessibilityNodeInfo.ACTION_CLICK),
                        "Clipboard toolbar action was not clickable");
                awaitPrefix("剪贴板历史默认关闭");
                require(waitNode("返回键盘", false).performAction(AccessibilityNodeInfo.ACTION_CLICK),
                        "Clipboard prompt back action was not clickable");
                await("q");
                require(!hasPrefix("剪贴板历史默认关闭"), "Back remained on clipboard opt-in prompt");
            });
            test("05_repeat_delete_release", () -> {
                fresh(InputType.TYPE_CLASS_TEXT); choose("中文 9键");
                runOnMainSync(() -> { field.setText("abcdefghijklmnopqrstuvwxyz0123456789"); field.setSelection(field.length()); });
                pause(300);
                touch(bounds("退格删除"), 1200, 250);
                int remaining = text().length();
                require(remaining <= 28, "Long hold did not repeat deletion: " + remaining);
                pause(800);
                require(text().length() == remaining, "Deletion continued after finger release");
                // Repeat while composing; asynchronous candidate refresh must not detach the held key.
                clearField(); choose("中文 9键");
                for (int i = 0; i < 8; i++) tap("ABC");
                touch(bounds("退格删除"), 1100, 250);
                tap("清空尚未上屏的拼音或笔画，不删除已输入文字"); await("键盘布局");
            });
            test("06_editor_switches", () -> {
                fresh(InputType.TYPE_CLASS_TEXT); tap("n"); tap("i");
                EditText[] password = new EditText[1];
                runOnMainSync(() -> { password[0] = host.getWindow().getDecorView().findViewWithTag("number_password"); password[0].requestFocus(); });
                pause(600); require(has("1") && !has("q"), "Numeric password kept alphabet keyboard");
                require(!hasPrefix("首选候选词 "), "Password displayed previous candidates");
                runOnMainSync(() -> field.requestFocus()); pause(600); require(hasKey("q"), "Text keyboard did not recover");
                for (int type : new int[]{InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI}) {
                    fresh(type);
                    if (type == InputType.TYPE_CLASS_PHONE) require(has("1"), "Phone field did not use numeric keys");
                    else require(hasKey("q"), "Text variation has no keyboard");
                }
            });
            test("07_rotation", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                for (int i = 0; i < 3; i++) {
                    ui.setRotation(UiAutomation.ROTATION_FREEZE_90); pause(1100);
                    reopenEditorIfHidden();
                    Rect landscape = bounds("q");
                    require(landscape.width() > 0 && landscape.height() > 25, "Landscape keys collapsed");
                    Bitmap display = ui.takeScreenshot();
                    require(display != null, "No landscape screenshot");
                    // The tablet Enter key can be labelled "下一项" and sits above the bottom row.
                    int keyArea = bounds("空格").bottom - landscape.top;
                    int displayHeight = display.getHeight(); display.recycle();
                    require(keyArea < displayHeight * 0.65f, "Landscape keyboard obscures host editor: " + keyArea + "/" + displayHeight);
                    screenshot("landscape-" + i);
                    ui.setRotation(UiAutomation.ROTATION_FREEZE_0); pause(1100);
                    reopenEditorIfHidden();
                    require(hasKey("q"), "Keyboard missing after rotation");
                }
            });
            test("08_panel_switch_stress", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                Rect initial = bounds("q");
                for (int i = 0; i < 25; i++) {
                    click("😊"); click("返回");
                    click("键盘布局"); clickPrefix("中文 9键，");
                    tap("123"); tap("返回");
                    awaitKey("ABC");
                    click("键盘布局"); clickPrefix("中文 26键，");
                    await("q"); pause(220);
                    Rect current = bounds("q");
                    require(current.equals(initial), "Keyboard bounds drift at cycle " + i
                            + ": initial=" + initial + ", current=" + current);
                }
            });
            test("09_background_restore", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                for (int i = 0; i < 5; i++) {
                    ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                    pause(350);
                    Intent intent = new Intent().setClassName(getTargetContext(), "com.example.offlineime.ImeTestActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    getTargetContext().startActivity(intent); pause(500);
                    runOnMainSync(() -> { field.requestFocus(); ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT); });
                    await("q");
                }
            });
            test("10_dark_and_height", () -> {
                preferences.edit().putBoolean("dark", true).putInt("key_height", 280).commit();
                fresh(InputType.TYPE_CLASS_TEXT); require(bounds("q").height() > 25, "Small keyboard collapsed"); screenshot("dark-small");
                preferences.edit().putBoolean("dark", false).putInt("key_height", 440).commit();
                fresh(InputType.TYPE_CLASS_TEXT); require(bounds("q").height() > 25, "Tall keyboard collapsed"); screenshot("light-tall");
            });
            test("11_service_unbind_rebind", () -> {
                preferences.edit().putBoolean("dark", false).putInt("key_height", 360).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                for (int i = 0; i < 5; i++) {
                    tap("n"); tap("i");
                    shell("ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME");
                    pause(450);
                    shell("ime set com.example.offlineime/.OfflineImeService");
                    pause(450);
                    runOnMainSync(() -> ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT));
                    await("q"); clearField();
                }
            });
            test("12_nine_gestures_and_default_geometry", () -> {
                preferences.edit().remove("key_height").commit();
                require(KeyboardSizing.height(preferences) == 260, "Default height differs from settings");
                fresh(InputType.TYPE_CLASS_TEXT); screenshot("default-qwerty");
                choose("中文 9键"); awaitKey("ABC"); screenshot("default-nine");
                Rect key = bounds("ABC"), bottom = bounds("空格");
                float density = getTargetContext().getResources().getDisplayMetrics().density;
                require(bottom.height() / density <= 54 && bottom.height() / density >= 40, "Bottom row stretched");
                require(Math.abs(key.height() - bounds("JKL").height()) <= 2, "T9 rows uneven");
                gesture(key, -36 * density, 80, false);
                require("2".equals(text()), "Up-swipe should insert one digit: " + text());
                gesture(key, -36 * density, 650, false);
                require("22".equals(text()), "Long-press then swipe duplicated digit: " + text());
                gesture(key, 0, 30, true);
                require("22".equals(text()), "Cancelled gesture committed input");
                // Tap the visual gap immediately outside the key, within its row.
                Rect gap = new Rect(key.right + 1, key.centerY(), key.right + 3, key.centerY() + 2);
                touch(gap, 650, 250);
                require("222".equals(text()), "Key gap swallowed or misrouted a press: " + text());
                tap("清空尚未上屏的拼音或笔画，不删除已输入文字");
            });
            test("13_key_feedback_lifecycle", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                final KeyButton[] button = new KeyButton[1]; final int[] clicks = {0};
                runOnMainSync(() -> {
                    ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), 0);
                    button[0] = new KeyButton(host, "2\nABC", false, KeyboardTheme.from(host, false));
                    button[0].setOnClickListener(v -> clicks[0]++);
                    host.setContentView(button[0]);
                });
                pause(250);
                keyEvent(button[0], MotionEvent.ACTION_DOWN); pause(55);
                boolean[] downFeedback = {false};
                runOnMainSync(() -> {
                    downFeedback[0] = button[0].isPressed()
                            && button[0].getScaleX() >= 0.97f && button[0].getScaleX() < 1f;
                });
                require(downFeedback[0], "DOWN did not set pressed feedback");
                keyEvent(button[0], MotionEvent.ACTION_CANCEL); pause(260);
                boolean[] cancelReset = {false};
                runOnMainSync(() -> cancelReset[0] = !button[0].isPressed()
                        && Math.abs(button[0].getScaleX() - 1) < .001f && clicks[0] == 0);
                require(cancelReset[0], "Cancel did not reset");
                for (int i = 0; i < 15; i++) {
                    keyEvent(button[0], MotionEvent.ACTION_DOWN); pause(12);
                    keyEvent(button[0], MotionEvent.ACTION_UP); pause(12);
                }
                pause(260);
                boolean[] tapsReset = {false};
                runOnMainSync(() -> tapsReset[0] = clicks[0] == 15
                        && Math.abs(button[0].getScaleX() - 1) < .001f);
                require(tapsReset[0], "Fast taps left animation or wrong count");
                runOnMainSync(() -> {
                    require(button[0].performAccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null),
                            "Accessibility click was not handled");
                    require(clicks[0] == 16, "Accessibility click must trigger exactly one key");
                    button[0].setRepeatDelete();
                });
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                runOnMainSync(() -> require(clicks[0] == 17, "Delete did not respond on DOWN"));
                runOnMainSync(() -> host.setContentView(new android.widget.TextView(host)));
                pause(550);
                runOnMainSync(() -> require(clicks[0] == 17 && !button[0].isPressed() && button[0].getScaleX() == 1f, "Detached key repeated or stayed pressed"));
            });
            test("47_unicode_delete_undo_and_session", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                runOnMainSync(() -> {
                    EditText target = new EditText(host);
                    String family = "👨‍👩‍👧‍👦";
                    String original = "A" + family + "e\u0301";
                    target.setText(original);
                    target.setSelection(target.length());
                    android.view.inputmethod.InputConnection connection =
                            new android.view.inputmethod.BaseInputConnection(target, true) {
                        @Override public android.text.Editable getEditable() { return target.getText(); }
                        @Override public android.view.inputmethod.ExtractedText getExtractedText(
                                android.view.inputmethod.ExtractedTextRequest request, int flags) {
                            android.view.inputmethod.ExtractedText value = new android.view.inputmethod.ExtractedText();
                            value.text = target.getText().toString();
                            value.partialStartOffset = -1;
                            value.selectionStart = target.getSelectionStart();
                            value.selectionEnd = target.getSelectionEnd();
                            return value;
                        }
                    };
                    SelectionEditController edits = new SelectionEditController();
                    long[] session = {7L};
                    KeyButton.DeleteAction run = edits.beginDeleteRun(() -> session[0], () -> {
                        edits.onKeyBegin("⌫");
                        edits.deleteFromEditor(connection, true, false, session[0], () -> {}, () -> {});
                    });
                    run.delete(true);
                    require(("A" + family).contentEquals(target.getText()), "Combining accent split on delete");
                    run.delete(false);
                    require("A".contentEquals(target.getText()), "Family emoji split on repeat");
                    require(edits.applyUndo(connection, 7L, false) && original.contentEquals(target.getText()),
                            "A held deletion should undo as one edit");
                    require(edits.applyUndo(connection, 7L, true) && "A".contentEquals(target.getText()),
                            "Redo changed the wrong range");
                    session[0]++;
                    run.delete(false);
                    require("A".contentEquals(target.getText()) && !edits.applyUndo(connection, session[0], false),
                            "A stale delete or undo crossed editor sessions");
                    edits.clearAll();
                    target.setText(original);
                    target.setSelection(original.length());
                    edits.moveCaretBy(connection, -2, true, original.length(), original.length());
                    require(target.getSelectionStart() == 1, "Cursor entered a grapheme cluster");
                });
            });
            test("45_panel_gesture_lifecycle", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                java.util.List<String> keys = new java.util.concurrent.CopyOnWriteArrayList<>();
                android.view.View[] button = new android.view.View[1];
                PanelGestures[] gestures = new PanelGestures[1];
                runOnMainSync(() -> {
                    // Exercise real View callbacks without starting a microphone or editing the host.
                    class TestService extends OfflineImeService {
                        TestService() { attachBaseContext(host); }
                        @Override public void onKey(String key) { keys.add(key); }
                    }
                    TestService service = new TestService();
                    gestures[0] = new PanelGestures(service);
                    button[0] = new android.view.View(service);
                    button[0].setOnClickListener(v -> keys.add("click"));
                    gestures[0].bindVoice(button[0]);
                    host.setContentView(button[0]);
                });
                pause(250);
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                keyEvent(button[0], MotionEvent.ACTION_UP);
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                pause(450);
                float slide = -60 * host.getResources().getDisplayMetrics().density;
                keyEvent(button[0], MotionEvent.ACTION_MOVE, slide);
                keyEvent(button[0], MotionEvent.ACTION_MOVE);
                keyEvent(button[0], MotionEvent.ACTION_CANCEL);
                require(keys.equals(java.util.Arrays.asList("click", "语音按住开始", "语音按住取消提示",
                        "语音按住恢复提示", "语音取消")), "Unexpected hold events: " + keys);
                keys.clear();
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                runOnMainSync(() -> gestures[0].cancel());
                pause(420);
                require(keys.isEmpty(), "Voice activated after editor change");
                runOnMainSync(() -> gestures[0].bindDelete(button[0]));
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                pause(android.view.ViewConfiguration.getLongPressTimeout() + 300L);
                keyEvent(button[0], MotionEvent.ACTION_UP);
                int count = keys.size();
                require(count >= 2 && !keys.contains("click"), "Delete did not repeat correctly: " + keys);
                pause(180);
                require(keys.size() == count, "Delete continued after release");
                keyEvent(button[0], MotionEvent.ACTION_DOWN);
                runOnMainSync(() -> host.setContentView(new android.view.View(host)));
                pause(android.view.ViewConfiguration.getLongPressTimeout() + 150L);
                require(keys.size() == count, "Detached panel still receives delete");
            });
            test("46_floating_drag_and_dock", () -> {
                preferences.edit().putString("tablet_preset_portrait", "floating")
                        .putInt("floating_height_portrait", 250).putInt("floating_y_portrait", 100).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                String handle = "拖动移动浮动键盘，拖到底部自动停靠";
                Rect pill = bounds(handle);
                drag(pill, 0, 36 * density(), 450);
                int saved = preferences.getInt("floating_y_portrait", -1);
                require(Math.abs(saved - 64) <= 3, "Single 36dp drag from 100dp saved " + saved);
                drag(bounds(handle), 0, 65 * density(), 500);
                require("center".equals(preferences.getString("tablet_preset_portrait", "")),
                        "Downward drag to bottom did not dock");
                require(!has(handle), "Floating handle remained after docking");
                awaitKey("q");
            });
            test("14_overlapping_fingers", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                Rect first = bounds("n"), second = bounds("i");
                long down = SystemClock.uptimeMillis();
                multiEvent(down, MotionEvent.ACTION_DOWN, 1, first, second);
                pause(30);
                multiEvent(down, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, first, second);
                pause(30);
                multiEvent(down, MotionEvent.ACTION_POINTER_UP, 2, first, second);
                pause(30);
                multiEvent(down, MotionEvent.ACTION_UP, 1, first, second);
                actions += 2; pause(400);
                require("ni".equals(text()), "Overlapping fingers dropped or duplicated text: " + text());
            });
            test("15_offline_handwriting_candidate", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                click("键盘布局"); click("手写");
                Rect area = bounds("手写输入区域");
                drawStroke(area, 0.15f, 0.50f, 0.85f, 0.50f);
                drawStroke(area, 0.50f, 0.15f, 0.50f, 0.85f);
                await("十");
                tap("十");
                require("十".equals(text()), "Handwriting candidate did not commit: " + text());
            });
            test("16_webview_composition_and_commit", () -> {
                freshWebView();
                tap("n"); tap("i"); await("你"); tap("你");
                require("你".equals(webText()), "WebView did not receive selected text: " + webText());
            });
            test("17_external_cursor_move_clears_composition", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                tap("n"); tap("i"); pause(250);
                require("ni".equals(text()), "Pinyin composing text was not present before cursor move: " + text());
                runOnMainSync(() -> field.setSelection(0));
                pause(300);
                tap("退格删除");
                require("ni".equals(text()), "Backspace edited stale composing text after cursor move: " + text());
            });
            test("18_landscape_picker_text_only_four_columns", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                ui.setRotation(UiAutomation.ROTATION_FREEZE_90); pause(1100);
                reopenEditorIfHidden();
                click("键盘布局"); pause(350);
                require(!has("键盘预览"), "Layout chooser should use text labels, not keyboard drawings");
                Rect qwertyZh = boundsPrefix("中文 26键，");
                Rect t9Zh = boundsPrefix("中文 9键，");
                Rect stroke = boundsPrefix("笔画输入，");
                Rect qwertyEn = boundsPrefix("English，");
                require(Math.abs(qwertyZh.top - t9Zh.top) <= 2
                                && Math.abs(t9Zh.top - stroke.top) <= 2
                                && Math.abs(stroke.top - qwertyEn.top) <= 2,
                        "Landscape first four layouts did not share one row");
                require(qwertyZh.left < t9Zh.left && t9Zh.left < stroke.left
                                && stroke.left < qwertyEn.left,
                        "Landscape layout order or columns are incorrect");
                screenshot("landscape-layout-text-only");
            });
            test("19_high_frequency_candidate_paging", () -> {
                preferences.edit().putString("candidate_count", "6").commit();
                fresh(InputType.TYPE_CLASS_TEXT); choose("中文 9键");
                long requestedAt = SystemClock.elapsedRealtime();
                for (String key : new String[]{"MNO", "GHI", "GHI", "ABC", "MNO"}) tap(key);
                awaitSelectableCandidates();
                require(has("你好"), "High-frequency first T9 candidate was missing");
                require(!has("1 你好"), "Candidate row should not show numeric labels");
                AccessibilityNodeInfo first = waitNode("首选候选词 ", true);
                CharSequence firstText = first.getText();
                require(firstText == null || !firstText.toString().matches(".*[a-zA-Z].*"),
                        "Candidate words should not carry per-word pinyin annotations: " + firstText);
                require(hasPrefix("选择读音 "),
                        "T9 pinyin paths were missing from the left vertical list");
                long deadline = SystemClock.elapsedRealtime() + 10000;
                while (ImePerformanceMonitor.completedCandidateMs("64426", requestedAt) < 0
                        && SystemClock.elapsedRealtime() < deadline) pause(70);
                require(ImePerformanceMonitor.completedCandidateMs("64426", requestedAt) >= 0,
                        "Nine-key complete candidate query did not finish");
                tap("展开候选词"); await("中文候选词");
                require(visibleCandidateWords().size() >= 6,
                        "Expanded candidate page did not use a dense candidate grid");
                for (AccessibilityWindowInfo window : ui.getWindows())
                    if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                        scrollContent(window.getRoot());
                pause(250);
                require(has("返回"), "Expanded candidate page disappeared while scrolling");
            });
            test("20_landscape_floating_keyboard", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                ui.setRotation(UiAutomation.ROTATION_FREEZE_90); pause(1100);
                reopenEditorIfHidden();
                Rect firstKey = bounds("q"), lastKey = bounds("p");
                int screenWidth = getTargetContext().getResources().getDisplayMetrics().widthPixels;
                float density = getTargetContext().getResources().getDisplayMetrics().density;
                int sideMargin = Math.round(24 * density);
                require(firstKey.left >= sideMargin && lastKey.right <= screenWidth - sideMargin,
                        "Landscape keyboard should float inside the display edges: " + firstKey + " / " + lastKey);
                int centerOffset = Math.abs((firstKey.left + lastKey.right) / 2 - screenWidth / 2);
                require(centerOffset <= Math.round(32 * density),
                        "Landscape floating keyboard is not centered in the display's safe area: screen=" + screenWidth
                                + ", first=" + firstKey + ", last=" + lastKey + ", offset=" + centerOffset);
                screenshot("landscape-floating-keyboard");
            });
            test("21_qwerty_ambiguous_pinyin_candidates", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                for (char key : "xian".toCharArray()) tap(String.valueOf(key));
                awaitSelectableCandidates();
                AccessibilityNodeInfo first = waitNode("首选候选词 ", true);
                CharSequence firstText = first.getText();
                require(firstText == null || !firstText.toString().matches(".*[a-zA-Z].*"),
                        "Candidate words should be plain Chinese text: " + firstText);
                // The xi + an reading can rank beyond the visible strip. Keep the raw xian input.
                if (!has("西安")) click("展开候选词");
                await("西安");
                click("西安");
                require("西安".equals(fieldText()), "Ambiguous xian candidate did not commit 西安: " + fieldText());
            });
            test("22_hot_word_candidate_matrix", () -> {
                preferences.edit().putString("default_layout", "qwerty")
                        .putBoolean("full_pinyin", true).putBoolean("short_pinyin", true)
                        .putBoolean("learn_words", false).commit();
                String[][] cases = {
                        {"2", "简拼", "sb", "社保"},
                        {"2", "全拼", "shebao", "社保"},
                        {"3", "简拼", "sjb", "世界杯"},
                        {"3", "全拼", "shijiebei", "世界杯"},
                        {"4", "简拼", "rgzn", "人工智能"},
                        {"4", "全拼", "rengongzhineng", "人工智能"},
                        {"2", "混拼", "zhg", "中国"},
                        {"5", "混拼", "gongzry", "工作人员"},
                        {"5", "简拼", "wxgzh", "微信公众号"},
                        {"5", "全拼", "weixingongzhonghao", "微信公众号"},
                        {"11", "整句全拼", "wojintianxiangchihuoguoranhouhuijia", "我今天想吃火锅然后回家"},
                };
                JSONArray matrix = new JSONArray();
                for (String[] sample : cases) {
                    if (hotInputFilter != null && !hotInputFilter.equals(sample[2])) continue;
                    fresh(InputType.TYPE_CLASS_TEXT);
                    long started = typeForCandidateTiming(sample[2]);
                    CandidateObservation observation = observeCandidate(sample[2], sample[3], started, 6000);
                    JSONObject item = new JSONObject();
                    item.put("length", sample[0]); item.put("inputMode", sample[1]);
                    item.put("input", sample[2]); item.put("expected", sample[3]);
                    item.put("firstSelectableMs", observation.firstSelectableMs);
                    item.put("targetSelectableMs", observation.targetSelectableMs);
                    item.put("fullResultMs", observation.fullResultMs);
                    item.put("candidateStableMs", observation.stableMs);
                    item.put("visibleCandidates", new JSONArray(observation.snapshot.visible));
                    item.put("selectableCandidates", new JSONArray(observation.snapshot.selectable));
                    item.put("targetStillSelectable", observation.snapshot.selectable.contains(sample[3]));
                    item.put("stableWindowMs", 250); matrix.put(item);
                    if (observation.snapshot.selectable.contains(sample[3])) {
                        try { click(sample[3]); item.put("committedText", fieldText()); }
                        catch (AssertionError error) { item.put("selectionError", error.toString()); }
                    }
                }
                write("hot-word-matrix.json", matrix.toString(2));
                require(matrix.length() > 0, "Hot word filter selected no samples: " + hotInputFilter);
                for (int i = 0; i < matrix.length(); i++) {
                    JSONObject sample = matrix.getJSONObject(i);
                    require(sample.getLong("targetSelectableMs") >= 0, sample.getString("input")
                            + " missed hot word " + sample.getString("expected")
                            + ": " + sample.getJSONArray("visibleCandidates"));
                    require(sample.getLong("fullResultMs") >= 0, sample.getString("input")
                            + " did not complete its full candidate query");
                    require(sample.getBoolean("targetStillSelectable"),
                            sample.getString("input") + " lost its target after the full result");
                    require(sample.getString("expected").equals(sample.optString("committedText")),
                            sample.getString("input") + " selected the wrong text: " + sample.optString("committedText"));
                }
            });
            test("44_ranked_candidate_commit", () -> {
                preferences.edit().putString("default_layout", "qwerty")
                        .putBoolean("full_pinyin", true).putBoolean("sentence_prediction", true)
                        .putBoolean("basic_context", true).putBoolean("learn_words", false).commit();
                for (String[] sample : new String[][] {
                        {"shi", "是"}, {"xiawuyaokaihui", "下午要开会"},
                        {"zhunishengrikuaile", "祝你生日快乐"}}) {
                    fresh(InputType.TYPE_CLASS_TEXT);
                    long start = typeRapid(sample[0]);
                    CandidateObservation result = observeCandidate(sample[0], sample[1], start, 10000);
                    require(result.stableMs >= 0 && !result.snapshot.selectable.isEmpty()
                            && sample[1].equals(result.snapshot.selectable.get(0)),
                            sample[0] + " unexpected first choice: " + result.snapshot.selectable);
                    click(sample[1]);
                    require(sample[1].equals(fieldText()), "Incorrect commit for " + sample[0]);
                }
            });
            test("53_full_pinyin_single_modes", () -> {
                String preference = DictionaryOptions.PREF_SINGLE_MODE;
                preferences.edit().remove(preference).putString("pinyin_scheme", "full")
                        .putString("default_layout", "qwerty").putBoolean("learn_words", false).commit();
                if (host != null) runOnMainSync(() -> host.finish());
                host = startActivitySync(new Intent().setClassName(getTargetContext(),
                        "com.example.offlineime.SettingsActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                clickAppPrefix("输入体验"); awaitApp("中文输出");
                String label = "全拼单字匹配模式";
                for (int i = 0; i < 4 && !appHasPrefix(label); i++) {
                    scrollContent(ui.getRootInActiveWindow());
                    pause(300);
                }
                awaitApp(label + "，当前精确匹配");
                String[] names = {"智能补全", "自由补全", "精确匹配"};
                String[] codes = {"smart", "free", "exact"};
                for (int i = 0; i < names.length; i++) {
                    clickAppPrefix(label);
                    clickApp(names[i]);
                    awaitApp(label + "，当前" + names[i]);
                    require(codes[i].equals(preferences.getString(preference, null)), "Mode did not persist");
                }
                fresh(InputType.TYPE_CLASS_TEXT);
                typeRapid("ni"); awaitSelectableWord("你");
                for (String other : new String[]{"年", "牛", "鸟", "娘", "您"}) {
                    require(!candidateSnapshot().selectable.contains(other), "ni suggested " + other);
                }
                screenshot("ni-exact");
                typeRapid("a"); awaitSelectableWord("年");
                click("年"); require("年".equals(fieldText()), "nia did not commit 年");
            });
            test("48_xiaohe_candidate_commit", () -> {
                preferences.edit().putString("default_layout", "qwerty").putString("pinyin_scheme", "xiaohe")
                        .putBoolean("learn_words", false).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                // Xiaohe key descriptions include the displayed initial or final.
                for (String key : new String[]{"iao n", "ch/i i", "ang h", "ao c"}) touch(bounds(key), 25, 0);
                awaitSelectableWord("你好");
                click("你好");
                require("你好".equals(fieldText()), "Xiaohe did not commit the full pair sequence: " + fieldText());
            });
            test("50_encrypted_snapshot_and_word_backup", () -> {
                Context context = getTargetContext();
                // Never read or rewrite a real personal store for this test.
                String name = "snapshot_test_" + java.util.UUID.randomUUID().toString().replace("-", "");
                String alias = "offline_ime_" + name;
                byte[] sample = new byte[65536];
                new java.util.Random(42).nextBytes(sample);
                try {
                    require(SecureLocalStore.writeSnapshot(context, name, alias, sample), "Base save failed");
                    sample[512] ^= 1;
                    sample[sample.length - 1] ^= 2;
                    require(SecureLocalStore.writeSnapshot(context, name, alias, sample), "Delta save failed");
                    require(java.util.Arrays.equals(sample, SecureLocalStore.readBytesResult(context, name, alias).value),
                            "Changed blocks did not round trip");
                    byte[] shorter = java.util.Arrays.copyOf(sample, 40001);
                    require(SecureLocalStore.writeSnapshot(context, name, alias, shorter), "Resize failed");
                    require(java.util.Arrays.equals(shorter, SecureLocalStore.readBytesResult(context, name, alias).value),
                            "Shortened snapshot did not round trip");
                    SecureLocalStore.markUnreadable(name);
                    require(!SecureLocalStore.writeSnapshot(context, name, alias, sample), "Overwrote unreadable data");
                    require(java.util.Arrays.equals(shorter, SecureLocalStore.readBytesResult(context, name, alias).value),
                            "Rejected write modified the snapshot");
                } finally {
                    require(SecureLocalStore.clear(context, name, alias), "Failed to clear test data");
                }

                CustomWordStore.Word word = CustomWordStore.validate("你好", "ni hao,ni'hao", "NH，64426", "测试", true, 42L);
                String json = new JSONObject().put("version", 1).put("words", new JSONArray().put(word.json())).toString();
                char[] password = "migration-sample".toCharArray();
                try {
                    String backup = WordBackup.encrypt(json, password);
                    require(WordBackup.encrypted(backup), "Missing encrypted backup format");
                    String restored = WordBackup.decrypt(backup, password);
                    require(json.equals(restored), "Backup contents changed");
                    CustomWordStore.Word imported = CustomWordStore.previewImport(restored).get(0);
                    require(imported.pinned && imported.createdAt == 42L && imported.readings.size() == 1
                            && imported.aliases.equals(java.util.Arrays.asList("nh", "64426")),
                            "Import lost word metadata");
                    password[0] ^= 1;
                    boolean rejected = false;
                    try { WordBackup.decrypt(backup, password); }
                    catch (Exception expected) { rejected = expected instanceof java.security.GeneralSecurityException; }
                    require(rejected, "Wrong backup password was accepted");
                } finally {
                    java.util.Arrays.fill(password, '\0');
                }
            });
            test("49_encrypted_word_manager", () -> {
                Context context = getTargetContext();
                preferences.edit().putBoolean("learn_words", false).commit();
                CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                byte[] originalWords = learnedBytes(context);
                try {
                    String records = "W\t行\txing\t8\t100\t1\nW\t行\thang\t3\t90\t0\nW\t好\thao\t1\t80\t4\n";
                    require(SecureLocalStore.write(context, "user_words", "offline_ime_words", records), "Seed failed");
                    long revision = preferences.getLong("user_words_revision", 0);
                    require(PinyinDictionary.renameManagedWord(context, "行", "型"), "Rename failed");
                    java.util.List<String[]> rows = PinyinDictionary.managedWords(context);
                    require(rows.size() == 2 && "型".equals(rows.get(0)[0]) && "hang".equals(rows.get(0)[1])
                            && "学习".equals(rows.get(0)[2]) && "型".equals(rows.get(1)[0])
                            && "xing".equals(rows.get(1)[1]) && "固定".equals(rows.get(1)[2]), "Lost readings or flags");
                    require(preferences.getLong("user_words_revision", 0) > revision, "Rename did not invalidate cache");
                    require(PinyinDictionary.deleteManagedWord(context, "型"), "Delete failed");
                    String[] remaining = NativeEngine.wordStoreRows(learnedBytes(context));
                    require(remaining.length == 1 && "W\t好\thao\t1\t80\t4".equals(remaining[0]), "Lost pending word");
                    String broken = records + "W\ttruncated";
                    require(SecureLocalStore.write(context, "user_words", "offline_ime_words", broken), "Seed failed");
                    revision = preferences.getLong("user_words_revision", 0);
                    require(!PinyinDictionary.deleteManagedWord(context, "行"), "Edited a damaged word store");
                    require(preferences.getLong("user_words_revision", 0) == revision &&
                            java.util.Arrays.equals(learnedBytes(context), broken.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                            "Failed edit changed the store or revision");
                } finally {
                    require(SecureLocalStore.writeBytes(context, "user_words", "offline_ime_words", originalWords),
                            "Could not restore learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis()).commit();
                }
            });
            test("37_pinyin_candidate_sequence", () -> {
                preferences.edit().putString("default_layout", "qwerty")
                        .putBoolean("full_pinyin", true).putBoolean("short_pinyin", true)
                        .putBoolean("mixed_pinyin", true).putBoolean("learn_words", false).commit();
                JSONArray sequence = new JSONArray();
                fresh(InputType.TYPE_CLASS_TEXT);
                CandidateObservation shortWord = observeCandidate("sb", "社保", typeRapid("sb"), 6000);
                sequence.put(candidateStep("sb", "社保", shortWord));
                require(shortWord.targetSelectableMs >= 0, "Rapid sb input missed 社保");
                tap("退格删除");
                require("s".equals(fieldText()), "Backspace did not leave the expected prefix: " + fieldText());
                CandidateObservation rewritten = observeCandidate("shijie", "世界", typeRapid("hijie"), 6000);
                sequence.put(candidateStep("shijie", "世界", rewritten));
                require(rewritten.targetSelectableMs >= 0, "Rewritten shijie missed 世界");
                click("世界");
                require("世界".equals(fieldText()), "Rewritten input committed stale text: " + fieldText());

                fresh(InputType.TYPE_CLASS_TEXT);
                typeRapid("wxgzh");
                for (int i = 0; i < 5; i++) touch(bounds("退格删除"), 25, 0);
                require(fieldText().isEmpty(), "Rapid deletion left stale composing text: " + fieldText());
                CandidateObservation replacement = observeCandidate("zg", "中国", typeRapid("zg"), 6000);
                sequence.put(candidateStep("zg after wxgzh", "中国", replacement));
                write("pinyin-candidate-sequence.json", sequence.toString(2));
                require(replacement.targetSelectableMs >= 0, "Replacement zg missed 中国");
                require(!replacement.snapshot.selectable.contains("微信公众号"),
                        "Superseded wxgzh remained selectable after zg");
                click("中国");
                require("中国".equals(fieldText()), "Replacement input committed stale text: " + fieldText());
            });
            test("38_nine_candidate_selection", () -> {
                preferences.edit().putString("default_layout", "qwerty")
                        .putBoolean("nine_key_swipe_numbers", true).putBoolean("full_pinyin", true)
                        .putBoolean("short_pinyin", true).commit();
                fresh(InputType.TYPE_CLASS_TEXT); choose("中文 9键");
                String two = "ABC，上滑或长按输入数字 2";
                String four = "GHI，上滑或长按输入数字 4";
                String six = "MNO，上滑或长按输入数字 6";
                Rect before = bounds(two);
                tap(six); tap(four);
                awaitPrefix("选择读音 ni，"); clickPrefix("选择读音 ni，");
                tap(four); tap(two);
                long started = SystemClock.elapsedRealtime();
                touch(bounds(six), 25, 0);
                CandidateObservation observation = observeCandidate("64426", "你好", started, 10000);
                require(observation.targetSelectableMs >= 0, "Locked ni path missed 你好: " + observation.snapshot.selectable);
                Rect after = bounds(two);
                require(Math.abs(after.top - before.top) <= 2 && after.height() == before.height(),
                        "Nine-key geometry changed during candidate updates");
                click("你好");
                require("你好".equals(fieldText()), "Nine-key candidate committed wrong text: " + fieldText());
            });
            test("39_candidate_replace_and_commit", () -> {
                preferences.edit().putString("default_layout", "qwerty").putBoolean("full_pinyin", true)
                        .putBoolean("short_pinyin", true).putBoolean("learn_words", false).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                CandidateObservation first = observeCandidate("nihao", "你好", typeRapid("nihao"), 10000);
                require(first.targetSelectableMs >= 0, "nihao missed 你好: " + first.snapshot.selectable);
                for (int i = 0; i < 5; i++) touch(bounds("退格删除"), 25, 0);
                require(fieldText().isEmpty(), "Backspace left composing text: " + fieldText());
                CandidateObservation replacement = observeCandidate("zhongguo", "中国", typeRapid("zhongguo"), 10000);
                require(replacement.targetSelectableMs >= 0, "zhongguo missed 中国: " + replacement.snapshot.selectable);
                require(!replacement.snapshot.selectable.contains("你好"), "Previous input remained selectable");
                click("中国");
                require("中国".equals(fieldText()), "Replacement candidate committed wrong text: " + fieldText());
            });
            test("40_selection_learns_immediately", () -> {
                Context context = getTargetContext();
                byte[] originalWords = learnedBytes(context);
                try {
                    require(SecureLocalStore.write(context, "user_words", "offline_ime_words", ""), "Could not isolate learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis())
                            .putBoolean("learn_words", true).putBoolean("privacy_mode", false)
                            .putBoolean("full_pinyin", true).putBoolean("short_pinyin", true)
                            .putBoolean("next_word_prediction", false).commit();
                    fresh(InputType.TYPE_CLASS_TEXT);
                    CandidateObservation first = observeCandidate("sb", "上班", typeRapid("sb"), 10000);
                    require(first.targetSelectableMs >= 0, "sb missed 上班: " + first.snapshot.selectable);
                    click("上班");
                    CandidateObservation repeated = observeCandidate("sb", "上班", typeRapid("sb"), 10000);
                    require(!repeated.snapshot.selectable.isEmpty() && "上班".equals(repeated.snapshot.selectable.get(0)),
                            "Previously chosen word was not promoted on the next input: " + repeated.snapshot.selectable);
                    click("上班");
                    require("上班上班".equals(fieldText()), "Repeated selection committed wrong text: " + fieldText());
                } finally {
                    preferences.edit().putBoolean("learn_words", false).commit();
                    CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                    require(SecureLocalStore.writeBytes(context, "user_words", "offline_ime_words", originalWords),
                            "Could not restore learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis()).commit();
                }
            });
            test("42_assembled_word_learns_immediately", () -> {
                Context context = getTargetContext();
                CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                byte[] originalWords = learnedBytes(context);
                try {
                    require(SecureLocalStore.write(context, "user_words", "offline_ime_words", ""), "Could not isolate learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis())
                            .putString("default_layout", "qwerty").putBoolean("learn_words", true)
                            .putBoolean("privacy_mode", false).putBoolean("full_pinyin", true)
                            .putBoolean("short_pinyin", true).putBoolean("next_word_prediction", false).commit();
                    fresh(InputType.TYPE_CLASS_TEXT);
                    long startedSeconds = System.currentTimeMillis() / 1000;
                    typeRapid("nihaopengyou"); awaitSelectableCandidates(); click("展开候选词");
                    for (int scroll = 0; scroll < 8 && !has("你好"); scroll++) {
                        for (AccessibilityWindowInfo window : ui.getWindows())
                            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) scrollContent(window.getRoot());
                        pause(200);
                    }
                    await("你好"); click("你好");
                    awaitSelectableWord("朋友"); click("朋友");
                    require("你好朋友".equals(fieldText()), "Assembled word committed incorrectly: " + fieldText());
                    CandidateObservation repeated = observeCandidate("nihaopengyou", "你好朋友", typeRapid("nihaopengyou"), 10000);
                    require(!repeated.snapshot.selectable.isEmpty()
                                    && "你好朋友".equals(repeated.snapshot.selectable.get(0)),
                            "Newly assembled word was not immediately promoted: " + repeated.snapshot.selectable);
                    // Hiding the IME flushes its delayed learning snapshot. Check the same
                    // six-column records as the word manager, including the pending flag.
                    hideAndDrainLearning();
                    String[] records = NativeEngine.wordStoreRows(learnedBytes(context));
                    require(records != null, "Could not decode the learned word snapshot");
                    boolean recorded = false;
                    for (String line : records) {
                        String[] fields = line.split("\\t", -1);
                        if (fields.length == 6 && "W".equals(fields[0]) && "你好朋友".equals(fields[1])
                                && Integer.parseInt(fields[3]) > 0 && Long.parseLong(fields[4]) >= startedSeconds
                                && (Integer.parseInt(fields[5]) & 6) == 0) recorded = true;
                    }
                    require(recorded, "Assembled word was not persisted as recent learning");
                } finally {
                    preferences.edit().putBoolean("learn_words", false).commit();
                    CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                    require(SecureLocalStore.writeBytes(context, "user_words", "offline_ime_words", originalWords),
                            "Could not restore learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis()).commit();
                }
            });
            test("43_learning_respects_privacy_settings", () -> {
                Context context = getTargetContext();
                CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                byte[] originalWords = learnedBytes(context);
                try {
                    require(SecureLocalStore.write(context, "user_words", "offline_ime_words", ""), "Could not isolate learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis())
                            .putBoolean("privacy_mode", true).putBoolean("learn_words", true)
                            .putBoolean("full_pinyin", true).putBoolean("short_pinyin", true).commit();
                    fresh(InputType.TYPE_CLASS_TEXT); typeRapid("sb"); awaitSelectableWord("上班"); click("上班");
                    hideAndDrainLearning();
                    require(learnedBytes(context).length == 0,
                            "Privacy mode stored a chosen word");
                    preferences.edit().putBoolean("privacy_mode", false).putBoolean("learn_words", false).commit();
                    fresh(InputType.TYPE_CLASS_TEXT); typeRapid("sb"); awaitSelectableWord("上班"); click("上班");
                    hideAndDrainLearning();
                    require(learnedBytes(context).length == 0,
                            "Disabled learning stored a chosen word");
                } finally {
                    preferences.edit().putBoolean("learn_words", false).commit();
                    CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
                    require(SecureLocalStore.writeBytes(context, "user_words", "offline_ime_words", originalWords),
                            "Could not restore learning data");
                    preferences.edit().putLong("user_words_revision", System.currentTimeMillis()).commit();
                }
            });
            test("29_simplified_traditional_stroke_and_mixed_english", () -> {
                HanConverter converter = HanConverter.get(getTargetContext());
                require("後臺頭髮😀ABC".equals(converter.toTraditional("后台头发😀ABC")),
                        "Bundled longest-match Simplified/Traditional conversion failed");
                StrokeInputDictionary strokes = StrokeInputDictionary.get(getTargetContext());
                java.util.List<PinyinDictionary.Entry> strokeValues = strokes.suggest(getTargetContext(), "1", 24);
                require(!strokeValues.isEmpty(), "Bundled stroke dictionary returned no candidates");
                boolean prefixStarted = false;
                for (PinyinDictionary.Entry entry : strokeValues) {
                    if (entry.matchTier == PinyinDictionary.TIER_PREFIX) prefixStarted = true;
                    else require(!prefixStarted, "Exact stroke candidate appeared after prefix candidates");
                }
                preferences.edit().putString("output_script", "traditional")
                        .putBoolean("mixed_english", true).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                for (char key : "hou".toCharArray()) tap(String.valueOf(key));
                await("後");
                clearField();
                for (char key : "hello".toCharArray()) tap(String.valueOf(key));
                await("hello");
                preferences.edit().putBoolean("mixed_english", false).commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                for (char key : "hello".toCharArray()) tap(String.valueOf(key));
                pause(700);
                require(!has("hello"), "English candidate remained after mixed input was disabled");
                preferences.edit().putString("output_script", "simplified").commit();
                fresh(InputType.TYPE_CLASS_TEXT); choose("笔画输入"); await("一 横");
                tap("一 横"); awaitPrefix("首选候选词 ");
                require(!visibleCandidateWords().isEmpty(), "Stroke keyboard did not publish candidates");
                screenshot("new-stroke-and-script");
            });
            test("30_editor_specific_layout_matrix", () -> {
                fresh(InputType.TYPE_CLASS_PHONE); require(has("+") && has("#"), "Phone layout keys missing");
                fresh(InputType.TYPE_CLASS_NUMBER); require(has("1") && has("."), "Number layout keys missing");
                fresh(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                require(has("."), "Decimal layout key missing");
                fresh(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
                require(has("-"), "Signed-number layout key missing");
                fresh(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
                require(has("/") && has("-"), "Date layout keys missing");
                fresh(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
                require(has(":"), "Time layout key missing");
                fresh(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                require(has("@") && has("."), "Email layout shortcuts missing");
                fresh(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                require(has("/") && has(".com"), "URI layout shortcuts missing");
                screenshot("editor-layout-uri");
            });
            test("31_clipboard_policy_and_batch_delete", () -> {
                ClipboardHistoryStore store = new ClipboardHistoryStore(getTargetContext());
                java.util.List<ClipboardHistoryStore.Entry> original = store.snapshot();
                try {
                    long now = System.currentTimeMillis();
                    preferences.edit().putBoolean("clipboard_enabled", true)
                            .putString("clipboard_limit", "10")
                            .putString("clipboard_retention_days", "1").commit();
                    store.clear();
                    java.util.ArrayList<ClipboardHistoryStore.Entry> seeded = new java.util.ArrayList<>();
                    seeded.add(new ClipboardHistoryStore.Entry("过期固定", now - 40L * 86400000L, true));
                    seeded.add(new ClipboardHistoryStore.Entry("已经过期", now - 2L * 86400000L, false));
                    for (int i = 0; i < 12; i++) seeded.add(new ClipboardHistoryStore.Entry("记录" + i, now - i * 1000L, false));
                    store.restore(seeded);
                    java.util.List<ClipboardHistoryStore.Entry> kept = store.listEntries();
                    require(kept.size() == 11, "Clipboard limit or pinned retention failed: " + kept.size());
                    require(kept.stream().anyMatch(entry -> entry.pinned && "过期固定".equals(entry.text)),
                            "Expired pinned clipboard entry was removed");
                    require(kept.stream().noneMatch(entry -> "已经过期".equals(entry.text)),
                            "Expired ordinary clipboard entry survived");
                    runOnMainSync(() -> ((android.content.ClipboardManager) getTargetContext()
                            .getSystemService(Context.CLIPBOARD_SERVICE)).clearPrimaryClip());
                    store.clear(); store.add("批量甲"); store.add("批量乙"); store.add("批量丙");
                    fresh(InputType.TYPE_CLASS_TEXT); click("剪贴板"); await("多选"); click("多选");
                    tap("批量乙"); tap("批量丙"); await("删除(2)"); click("删除(2)");
                    // The IME writes through a separate store on the personal-data executor.
                    java.util.List<ClipboardHistoryStore.Entry> after = PersonalDataIO.EXECUTOR.submit(() -> {
                        store.releaseMemory();
                        return store.listEntries();
                    }).get(5, java.util.concurrent.TimeUnit.SECONDS);
                    require(after.stream().anyMatch(entry -> "批量甲".equals(entry.text))
                                    && after.stream().noneMatch(entry -> "批量乙".equals(entry.text)
                                    || "批量丙".equals(entry.text)),
                            "Clipboard batch deletion removed the wrong entries");
                    screenshot("clipboard-batch-delete");
                } finally {
                    try {
                        store.releaseMemory();
                        store.clear(); store.restore(original);
                    } finally {
                        store.close();
                    }
                }
            });
            test("32_space_trackpad_and_selection", () -> {
                fresh(InputType.TYPE_CLASS_TEXT);
                runOnMainSync(() -> { field.setText("abcdef"); field.setSelection(6); });
                drag(bounds("空格"), -180, 0, 220);
                int moved = selectionStart();
                require(moved < 6, "Space trackpad did not move the caret: " + moved);
                runOnMainSync(() -> field.setSelection(6));
                pause(180);
                drag(bounds("空格"), 0, -140, 180);
                drag(bounds("空格"), -150, 0, 180);
                int start = selectionStart(), end = selectionEnd();
                require(start < end && end == 6, "Space selection mode did not extend selection: " + start + ".." + end);
                screenshot("space-trackpad-selection");
                fresh(InputType.TYPE_CLASS_TEXT);
                verifyHeldSpaceCursor("qwerty");
                choose("中文 9键");
                verifyHeldSpaceCursor("nine");
                tap("中/英"); awaitKey("q");
                verifyHeldSpaceCursor("english");
                runOnMainSync(() -> { field.setText("abc"); field.setSelection(1); });
                pause(180); tap("空格");
                require("a bc".equals(fieldText()), "Normal Space tap no longer inserts a space: " + fieldText());
            });
            test("36_editor_direction_pad_and_actions", () -> {
                fresh(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                runOnMainSync(() -> {
                    field.setSingleLine(false); field.setMaxLines(3);
                    field.setText("abc\ndef\nghi"); field.setSelection(5);
                });
                pause(200); click("文本编辑"); await("全选");
                Rect left = bounds("光标左移，长按连续移动"), right = bounds("光标右移，长按连续移动"), up = bounds("光标上移"), down = bounds("光标下移");
                require(up.centerX() > left.centerX() && up.centerX() < right.centerX()
                                && Math.abs(up.centerX() - down.centerX()) <= 2
                                && up.bottom <= left.top && down.top >= left.bottom
                                && Math.abs(left.centerY() - right.centerY()) <= 2,
                        "Direction controls do not form a cross");
                AccessibilityNodeInfo actionArea = waitNode("文本编辑操作区", false);
                for (String action : new String[]{"全选", "复制", "剪切", "粘贴", "退格",
                        "开启选择模式", "撤销", "重做", "更多"}) {
                    AccessibilityNodeInfo control = walk(actionArea, action, false);
                    require(control != null, "Missing editing action: " + action);
                    Rect actionBounds = new Rect(); control.getBoundsInScreen(actionBounds);
                    require(actionBounds.left > right.right, "Editing action is not to the right: " + action);
                }
                screenshot("editor-direction-pad");
                tap("光标左移，长按连续移动"); require(selectionStart() == 4, "Left arrow did not move one character");
                tap("光标右移，长按连续移动"); require(selectionStart() == 5, "Right arrow did not move one character");
                tap("光标上移"); require(selectionStart() < 4, "Up arrow did not move to previous line");
                tap("光标下移"); require(selectionStart() >= 4 && selectionStart() < 8, "Down arrow did not move to next line");
                tap("全选");
                require(selectionStart() == 0 && selectionEnd() == fieldText().length(), "Select all lost its selection");
                tap("复制"); tap("退格"); require(fieldText().isEmpty(), "Delete did not remove the selected text");
                tap("粘贴"); require("abc\ndef\nghi".equals(fieldText()), "Paste did not restore copied text");
                tap("全选"); tap("剪切"); require(fieldText().isEmpty(), "Cut did not remove selected text");
                tap("粘贴"); tap("全选"); tap("更多");
                editorMenuItem("行首，移动到开头");
                editorMenuItem("行尾，移动到结尾");
                editorMenuItem("剪贴板");
                editorMenuItem("返回键盘");
                clickNode(editorMenuItem("删词，删除光标前的一个词"));
                require(fieldText().isEmpty(), "Word deletion did not remove selected text");
                screenshot("editor-selection-delete");
                tap("更多"); clickNode(editorMenuItem("返回键盘")); awaitKey("q");
            });
            test("33_emoji_toolbar_and_candidate_sizing", () -> {
                preferences.edit().putString("candidate_font_size", "15")
                        .putString("candidate_bar_height", "40")
                        .putString("expanded_candidate_density", "compact").commit();
                fresh(InputType.TYPE_CLASS_TEXT);
                Rect toolbar = bounds("😊"); click("😊"); await("最近");
                Rect emojiNavigation = bounds("搜索表情");
                require(Math.abs(toolbar.top - emojiNavigation.top) <= Math.round(8 * density()),
                        "Emoji navigation did not occupy the toolbar row");
                click("返回键盘"); awaitKey("q"); for (char key : "ni".toCharArray()) tap(String.valueOf(key));
                Rect compact = boundsPrefix("首选候选词 ");
                preferences.edit().putString("candidate_font_size", "21")
                        .putString("candidate_bar_height", "52")
                        .putString("expanded_candidate_density", "comfortable").commit();
                fresh(InputType.TYPE_CLASS_TEXT); for (char key : "ni".toCharArray()) tap(String.valueOf(key));
                Rect tall = boundsPrefix("首选候选词 ");
                require(tall.height() >= compact.height(), "Candidate height preference was ignored");
                require(bounds("q").top > tall.bottom, "Candidate bar overlaps the keyboard rows");
                for (String haptic : new String[]{"off", "light", "standard", "strong"}) {
                    preferences.edit().putString("haptic_strength", haptic).commit(); tap("q"); tap("退格删除");
                }
                for (String sound : new String[]{"off", "low", "medium", "high"}) {
                    preferences.edit().putString("sound_volume", sound).commit(); tap("q"); tap("退格删除");
                }
                screenshot("candidate-size-comfortable");
            });
            test("34_settings_secondary_page_lifecycle", () -> {
                if (host != null) runOnMainSync(() -> host.finish());
                host = startActivitySync(new Intent().setClassName(getTargetContext(),
                        "com.example.offlineime.SettingsActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                clickAppPrefix("输入体验"); awaitApp("中文输出");
                waitAppNode("简体中文", true); clickAppPrefix("简体中文");
                awaitApp("繁体中文"); clickApp("繁体中文");
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); pause(250);
                require(appHasPrefix("输入体验"), "Settings secondary page did not return to the main page");
                clickAppPrefix("剪贴板");
                for (int i = 0; i < 3 && !appHasPrefix("普通历史数量"); i++) {
                    scrollContent(ui.getRootInActiveWindow());
                    pause(300);
                }
                awaitApp("普通历史数量");
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); pause(250);
                require(appHasPrefix("剪贴板"), "Settings clipboard page crashed or failed to return");
                screenshot("settings-secondary-pages");
            });
        } catch (Throwable error) {
            failures++;
            summary.putString("fatal", android.util.Log.getStackTraceString(error));
        } finally {
            if (ui != null) ui.setRotation(UiAutomation.ROTATION_UNFREEZE);
            if (saved != null) {
                restorePreferences(preferences, saved);
            }
            if (savedKeyboardState != null && keyboardPreferences != null)
                restorePreferences(keyboardPreferences, savedKeyboardState);
            try {
                JSONObject report = new JSONObject(); report.put("phase", phase); report.put("group", requestedGroup);
                report.put("failures", failures);
                report.put("touchActions", actions); report.put("cases", results); report.put("fatal", summary.getString("fatal", ""));
                report.put("rotationReactivations", rotationReactivations);
                write("results.json", report.toString(2));
            } catch (Exception ignored) {}
            summary.putInt("failures", failures); summary.putInt("touchActions", actions);
            summary.putString("stream", "Frontend stability: " + results.length() + " cases, " + failures + " failures, " + actions + " touch actions.\n");
            finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, summary);
        }
    }

    private void multiEvent(long down, int action, int count, Rect first, Rect second) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            int id = count == 1 && action == MotionEvent.ACTION_UP ? 1 : i;
            properties[i] = new MotionEvent.PointerProperties(); properties[i].id = id;
            properties[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            Rect rect = id == 0 ? first : second;
            coords[i].x = rect.centerX(); coords[i].y = rect.centerY(); coords[i].pressure = 1; coords[i].size = 1;
        }
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count,
                properties, coords, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        ui.injectInputEvent(event, true); event.recycle();
    }
    private void keyEvent(android.view.View button, int action) {
        keyEvent(button, action, 0f);
    }
    private void keyEvent(android.view.View button, int action, float deltaY) {
        runOnMainSync(() -> {
            long now = SystemClock.uptimeMillis();
            MotionEvent event = MotionEvent.obtain(now, now, action, button.getWidth() / 2f, button.getHeight() / 2f + deltaY, 0);
            button.dispatchTouchEvent(event); event.recycle();
        });
    }
    private void gesture(Rect rect, float deltaY, long hold, boolean cancel) {
        long down = SystemClock.uptimeMillis();
        inject(down, MotionEvent.ACTION_DOWN, rect.centerX(), rect.centerY()); pause(hold);
        if (deltaY != 0) inject(down, MotionEvent.ACTION_MOVE, rect.centerX(), rect.centerY() + deltaY);
        inject(down, cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, rect.centerX(), rect.centerY() + deltaY);
        actions++; pause(300);
    }
    private void drag(Rect rect, float deltaX, float deltaY, long settle) {
        long down = SystemClock.uptimeMillis();
        inject(down, MotionEvent.ACTION_DOWN, rect.centerX(), rect.centerY());
        for (int step = 1; step <= 6; step++) {
            float ratio = step / 6f;
            inject(down, MotionEvent.ACTION_MOVE, rect.centerX() + deltaX * ratio,
                    rect.centerY() + deltaY * ratio);
            pause(18);
        }
        inject(down, MotionEvent.ACTION_UP, rect.centerX() + deltaX, rect.centerY() + deltaY);
        actions++; pause(settle);
    }
    private void inject(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(event, true); event.recycle();
    }
    private void verifyHeldSpaceCursor(String layout) {
        runOnMainSync(() -> { field.setText("abcdefghij"); field.setSelection(5); });
        pause(220);
        Rect space = bounds("空格");
        long down = SystemClock.uptimeMillis();
        inject(down, MotionEvent.ACTION_DOWN, space.centerX(), space.centerY());
        pause(android.view.ViewConfiguration.getLongPressTimeout() + 150L);
        require("abcdefghij".equals(fieldText()), "Holding Space inserted text in " + layout);
        float offset = 25 * density();
        inject(down, MotionEvent.ACTION_MOVE, space.centerX() - offset, space.centerY());
        pause(180);
        require(selectionStart() == 3 && selectionEnd() == 3, "Held Space left drag failed in " + layout);
        inject(down, MotionEvent.ACTION_MOVE, space.centerX() + offset, space.centerY());
        pause(180);
        require(selectionStart() == 7 && selectionEnd() == 7, "Held Space reversed/right drag failed in " + layout);
        float outsideX = Math.max(8, space.left - 20 * density());
        inject(down, MotionEvent.ACTION_MOVE, outsideX, space.centerY());
        pause(180);
        require(selectionStart() < 7, "Cursor drag stopped outside Space in " + layout);
        inject(down, MotionEvent.ACTION_UP, outsideX, space.centerY());
        actions++; pause(200);
        require("abcdefghij".equals(fieldText()), "Cursor gesture committed a space in " + layout);
        gesture(space, 0, android.view.ViewConfiguration.getLongPressTimeout() + 100L, true);
        require("abcdefghij".equals(fieldText()), "Cancelled Space hold inserted text in " + layout);
        screenshot("space-hold-" + layout);
    }
    private boolean scrollContent(AccessibilityNodeInfo node) {
        return scrollContent(node, "android.widget.ScrollView");
    }
    private boolean scrollContent(AccessibilityNodeInfo node, String className) {
        if (node == null) return false;
        if (className.contentEquals(node.getClassName()))
            return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        for (int i = 0; i < node.getChildCount(); i++) if (scrollContent(node.getChild(i), className)) return true;
        return false;
    }
    private interface Checked { void run() throws Exception; }
    private String fieldText() {
        java.util.concurrent.atomic.AtomicReference<String> value = new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(() -> value.set(field.getText().toString())); return value.get();
    }
    private void test(String name, Checked body) throws Exception {
        if (onlyCase != null && !onlyCase.equals(name)) return;
        String group = testGroup(name);
        if (!"all".equals(requestedGroup) && !group.equals(requestedGroup)) return;
        restorePreferences(baseline);
        keyboardPreferences.edit().clear().commit();
        JSONObject item = new JSONObject(); item.put("name", name); item.put("group", group);
        long started = SystemClock.uptimeMillis();
        try { body.run(); item.put("status", "PASS"); }
        catch (Throwable error) {
            failures++; item.put("status", "FAIL"); item.put("error", error.toString());
            try {
                if (field != null) item.put("fieldText", fieldText());
                CandidateSnapshot snapshot = candidateSnapshot();
                item.put("visibleCandidates", new JSONArray(snapshot.visible));
                item.put("selectableCandidates", new JSONArray(snapshot.selectable));
            } catch (Throwable ignored) { /* Preserve the original failure. */ }
            screenshot(name + "-failure");
        }
        finally {
            // Dismiss a path/menu popup or the current input view so one failed
            // interaction cannot obscure every later case. Each case relaunches
            // the editor it needs.
            ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            pause(180);
        }
        item.put("durationMs", SystemClock.uptimeMillis() - started); results.put(item);
        Bundle progress = new Bundle(); progress.putString("stream", item.toString() + "\n"); sendStatus(0, progress);
    }
    private String testGroup(String name) {
        if (name.startsWith("44_") || name.startsWith("26_") || name.startsWith("25_") || name.startsWith("27_") || name.startsWith("37_")
                || name.startsWith("19_") || name.startsWith("21_") || name.startsWith("22_")) return "input";
        if (name.startsWith("05_") || name.startsWith("07_") || name.startsWith("08_")
                || name.startsWith("09_") || name.startsWith("11_") || name.startsWith("13_")
                || name.startsWith("14_") || name.startsWith("28_")) return "stability";
        if (name.startsWith("51_") || name.startsWith("52_") || name.startsWith("00_") || name.startsWith("03_") || name.startsWith("04_")
                || name.startsWith("15_") || name.startsWith("18_") || name.startsWith("20_")
                || name.startsWith("23_") || name.startsWith("24_")) return "panels";
        if (name.startsWith("35_")) return "performance";
        if (name.matches("(29|30|31|32|33|34|36)_.*")) return "features";
        return "smoke";
    }
    private void restorePreferences(Map<String, ?> values) {
        restorePreferences(preferences, values);
    }
    private void restorePreferences(SharedPreferences target, Map<String, ?> values) {
        if (values == null || target == null) return;
        SharedPreferences.Editor editor = target.edit().clear();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            Object value = entry.getValue(); String key = entry.getKey();
            if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
            else if (value instanceof Float) editor.putFloat(key, (Float) value);
            else if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof java.util.Set) editor.putStringSet(key, (java.util.Set<String>) value);
        }
        editor.commit();
    }
    private void fresh(int type) {
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0);
        if (host != null) runOnMainSync(() -> host.finish());
        Intent intent = new Intent().setClassName(getTargetContext(), "com.example.offlineime.ImeTestActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        host = startActivitySync(intent);
        runOnMainSync(() -> {
            field = host.getWindow().getDecorView().findViewWithTag("normal_text");
            field.setInputType(type); field.setText(""); field.requestFocus();
            ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
        int inputClass = type & InputType.TYPE_MASK_CLASS;
        String readyKey = inputClass == InputType.TYPE_CLASS_PHONE
                || inputClass == InputType.TYPE_CLASS_NUMBER
                || inputClass == InputType.TYPE_CLASS_DATETIME ? "1" : "q";
        if ("q".equals(readyKey) && "xiaohe".equals(preferences.getString("pinyin_scheme", "full")))
            readyKey = "iu q";
        pause(850);
        try {
            waitKey(readyKey);
        } catch (AssertionError notReady) {
            runOnMainSync(() -> {
                field.requestFocus();
                InputMethodManager manager = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
                manager.restartInput(field);
                manager.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            });
            pause(900);
            waitKey(readyKey);
        }
        pause(350);
    }
    private void freshWebView() {
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0);
        if (host != null) runOnMainSync(() -> host.finish());
        Intent intent = new Intent().setClassName(getTargetContext(), "com.example.offlineime.ImeTestWebViewActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        host = startActivitySync(intent);
        runOnMainSync(() -> {
            WebView editor = host.getWindow().getDecorView().findViewWithTag("web_editor");
            require(editor != null, "WebView host was not created");
            editor.requestFocus();
            editor.evaluateJavascript("document.getElementById('web_text').focus()", null);
            ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        });
        pause(1200);
        awaitKey("q");
    }
    private String webText() throws Exception {
        AtomicReference<String> result = new AtomicReference<>("");
        CountDownLatch complete = new CountDownLatch(1);
        runOnMainSync(() -> {
            WebView editor = host.getWindow().getDecorView().findViewWithTag("web_editor");
            editor.evaluateJavascript("document.getElementById('web_text').value", value -> {
                try { result.set(new org.json.JSONArray("[" + value + "]").getString(0)); }
                catch (Exception error) { result.set("<decode error: " + error.getClass().getSimpleName() + ">"); }
                complete.countDown();
            });
        });
        if (!complete.await(3, TimeUnit.SECONDS)) throw new AssertionError("WebView value read timed out");
        return result.get();
    }
    private int selectionStart() {
        int[] value = {-1}; runOnMainSync(() -> value[0] = field.getSelectionStart()); return value[0];
    }
    private int selectionEnd() {
        int[] value = {-1}; runOnMainSync(() -> value[0] = field.getSelectionEnd()); return value[0];
    }
    private float density() { return getTargetContext().getResources().getDisplayMetrics().density; }
    private void drawStroke(Rect area, float startX, float startY, float endX, float endY) {
        long down = SystemClock.uptimeMillis();
        float x1 = area.left + area.width() * startX, y1 = area.top + area.height() * startY;
        float x2 = area.left + area.width() * endX, y2 = area.top + area.height() * endY;
        inject(down, MotionEvent.ACTION_DOWN, x1, y1); pause(25);
        for (int step = 1; step < 8; step++) {
            float ratio = step / 8f;
            inject(down, MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * ratio, y1 + (y2 - y1) * ratio);
            pause(8);
        }
        inject(down, MotionEvent.ACTION_UP, x2, y2);
        actions++; pause(420);
    }
    private void clearField() { runOnMainSync(() -> { field.setText(""); ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field); }); pause(350); }
    private String text() { String[] value = {""}; runOnMainSync(() -> value[0] = field.getText().toString()); return value[0]; }
    private void choose(String name) { click("键盘布局"); clickPrefix(name + "，"); }
    private void reopenEditorIfHidden() {
        long until = SystemClock.uptimeMillis() + 4500;
        do {
            if (hasKey("q")) return;
            // On this API 37 emulator, activity recreation can temporarily hide
            // the editor before the input view is restored. Retry across frames.
            for (AccessibilityWindowInfo window : ui.getWindows()) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo node = walk(window.getRoot(), "normal_text", false);
                if (node != null) {
                    Rect r = new Rect(); node.getBoundsInScreen(r); touch(r, 25, 550);
                    rotationReactivations++;
                    if (hasKey("q")) return;
                }
            }
            pause(180);
        } while (SystemClock.uptimeMillis() < until);
        // Some API 37 emulator rotations remove the test host window instead of
        // recreating it. Relaunch a fresh editor in the current orientation so
        // the keyboard itself can still be verified after rotation.
        if (host != null) runOnMainSync(() -> host.finish());
        Intent intent = new Intent().setClassName(getTargetContext(), "com.example.offlineime.ImeTestActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        host = startActivitySync(intent);
        runOnMainSync(() -> {
            field = host.getWindow().getDecorView().findViewWithTag("normal_text");
            field.setInputType(InputType.TYPE_CLASS_TEXT); field.setText(""); field.requestFocus();
            ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
        pause(850); awaitKey("q"); rotationReactivations++;
    }
    private Map<Character, Rect> letterBounds(String letters) { Map<Character, Rect> map = new LinkedHashMap<>(); for (char c : letters.toCharArray()) map.put(c, bounds(String.valueOf(c))); return map; }
    private static final class CandidateSnapshot {
        final java.util.List<String> visible = new java.util.ArrayList<>();
        final java.util.List<String> selectable = new java.util.ArrayList<>();
        String signature() { return visible.toString() + '|' + selectable.toString(); }
    }
    private static final class CandidateObservation {
        final CandidateSnapshot snapshot;
        final long firstSelectableMs, targetSelectableMs, fullResultMs, stableMs;
        CandidateObservation(CandidateSnapshot snapshot, long firstSelectableMs, long targetSelectableMs,
                long fullResultMs, long stableMs) {
            this.snapshot = snapshot; this.firstSelectableMs = firstSelectableMs;
            this.targetSelectableMs = targetSelectableMs; this.fullResultMs = fullResultMs;
            this.stableMs = stableMs;
        }
    }
    /** Measure from the last key press, excluding the earlier keys' deliberate touch pacing. */
    private long typeForCandidateTiming(String input) {
        require(!input.isEmpty(), "Timed input must not be empty");
        for (int i = 0; i < input.length() - 1; i++) tap(String.valueOf(input.charAt(i)));
        Rect finalKey = bounds(String.valueOf(input.charAt(input.length() - 1)));
        long started = SystemClock.elapsedRealtime();
        touch(finalKey, 25, 0);
        return started;
    }
    private long typeRapid(String input) {
        require(!input.isEmpty(), "Rapid input must not be empty");
        long finalStarted = -1;
        for (int i = 0; i < input.length(); i++) {
            Rect key = bounds(String.valueOf(input.charAt(i)));
            if (i == input.length() - 1) finalStarted = SystemClock.elapsedRealtime();
            touch(key, 25, 0);
        }
        return finalStarted;
    }
    private JSONObject candidateStep(String input, String expected, CandidateObservation observed) throws Exception {
        return new JSONObject().put("input", input).put("expected", expected)
                .put("firstSelectableMs", observed.firstSelectableMs)
                .put("targetSelectableMs", observed.targetSelectableMs)
                .put("fullResultMs", observed.fullResultMs)
                .put("candidateStableMs", observed.stableMs)
                .put("visibleCandidates", new JSONArray(observed.snapshot.visible))
                .put("selectableCandidates", new JSONArray(observed.snapshot.selectable));
    }
    /** Observe selectable words, the completed query, and a quiet rendered strip separately. */
    private CandidateObservation observeCandidate(String input, String expected, long started, long timeoutMs) {
        long first = -1, target = -1, full = -1, stable = -1, changedAt = started;
        String previous = null;
        CandidateSnapshot snapshot = new CandidateSnapshot();
        while (SystemClock.elapsedRealtime() - started < timeoutMs) {
            snapshot = candidateSnapshot();
            long now = SystemClock.elapsedRealtime();
            String signature = snapshot.signature();
            if (!signature.equals(previous)) { previous = signature; changedAt = now; stable = -1; }
            if (first < 0 && !snapshot.selectable.isEmpty()) first = now - started;
            if (target < 0 && snapshot.selectable.contains(expected)) target = now - started;
            if (full < 0) full = ImePerformanceMonitor.completedCandidateMs(input, started);
            if (target >= 0 && full >= 0 && now - changedAt >= 250
                    && now - started - full >= 250) stable = now - started;
            if (target >= 0 && full >= 0 && stable >= 0) break;
            pause(35);
        }
        return new CandidateObservation(snapshot, first, target, full, stable);
    }
    private CandidateSnapshot candidateSnapshot() {
        CandidateSnapshot snapshot = new CandidateSnapshot();
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null && "com.example.offlineime".contentEquals(root.getPackageName()))
                collectCandidateWords(root, snapshot);
        }
        return snapshot;
    }
    private java.util.List<String> visibleCandidateWords() {
        return candidateSnapshot().visible;
    }
    private void awaitSelectableCandidates() {
        long until = SystemClock.uptimeMillis() + 10000;
        do {
            if (!candidateSnapshot().selectable.isEmpty()) return;
            pause(70);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("No selectable candidates for the current input");
    }
    private void awaitSelectableWord(String word) {
        long until = SystemClock.uptimeMillis() + 10000;
        do {
            if (candidateSnapshot().selectable.contains(word)) return;
            pause(70);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing selectable candidate: " + word);
    }
    // Rust can persist arbitrary bytes. A UTF-8 round trip would corrupt the saved fixture.
    private byte[] learnedBytes(Context context) {
        SecureLocalStore.BytesReadResult read = SecureLocalStore.readBytesResult(
                context, "user_words", "offline_ime_words");
        require(read.succeeded(), "Could not read learning data");
        return read.value;
    }

    private void hideAndDrainLearning() throws Exception {
        runOnMainSync(() -> ((InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(field.getWindowToken(), 0));
        long deadline = SystemClock.uptimeMillis() + 5000;
        while (hasKey("q") && SystemClock.uptimeMillis() < deadline) pause(50);
        require(!hasKey("q"), "IME did not hide before the learning snapshot check");
        waitForIdleSync();
        CustomWordStore.IO.submit(() -> { }).get(30, TimeUnit.SECONDS);
    }

    private void collectCandidateWords(AccessibilityNodeInfo node, CandidateSnapshot snapshot) {
        if (node == null) return;
        CharSequence description = node.getContentDescription();
        if (node.isVisibleToUser() && description != null) {
            String label = description.toString();
            String word = label.startsWith("首选候选词 ") ? label.substring("首选候选词 ".length())
                    : label.startsWith("候选词 ") ? label.substring("候选词 ".length()) : null;
            if (word != null) {
                snapshot.visible.add(word);
                if (node.isEnabled()) snapshot.selectable.add(word);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) collectCandidateWords(node.getChild(i), snapshot);
    }
    private boolean has(String label) { return find(label, false) != null; }
    private int countNodes(String label) {
        int total = 0;
        for (AccessibilityWindowInfo window : ui.getWindows())
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) total += countNodes(window.getRoot(), label);
        return total;
    }
    private int countNodes(AccessibilityNodeInfo node, String label) {
        if (node == null) return 0;
        int count = label.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription()) ? 1 : 0;
        for (int i = 0; i < node.getChildCount(); i++) count += countNodes(node.getChild(i), label);
        return count;
    }
    private boolean hasPrefix(String label) { return find(label, true) != null; }
    private void await(String label) { waitNode(label, false); }
    private void awaitPrefix(String label) { waitNode(label, true); }
    private AccessibilityNodeInfo waitNode(String label, boolean prefix) {
        long until = SystemClock.uptimeMillis() + 7000;
        do { AccessibilityNodeInfo node = find(label, prefix); if (node != null) return node; pause(70); } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing visible IME control: " + label);
    }
    private AccessibilityNodeInfo find(String label, boolean prefix) {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !"com.example.offlineime".contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo node = walkDescription(root, label, prefix);
            if (node == null) node = walk(root, label, prefix);
            if (node != null) return node;
        }
        return null;
    }
    private AccessibilityNodeInfo walk(AccessibilityNodeInfo node, String label, boolean prefix) {
        if (node == null) return null;
        String desc = node.getContentDescription() == null ? "" : node.getContentDescription().toString();
        String text = node.getText() == null ? "" : node.getText().toString();
        if (node.isVisibleToUser() && (prefix ? desc.startsWith(label) || text.startsWith(label) : desc.equals(label) || text.equals(label))) return node;
        for (int i = 0; i < node.getChildCount(); i++) { AccessibilityNodeInfo found = walk(node.getChild(i), label, prefix); if (found != null) return found; }
        return null;
    }
    private AccessibilityNodeInfo walkDescription(AccessibilityNodeInfo node, String label, boolean prefix) {
        if (node == null) return null;
        String description = node.getContentDescription() == null ? "" : node.getContentDescription().toString();
        // The stacked key description changes from a space to a line break after a case refresh.
        if (label.indexOf(' ') >= 0) description = description.replace('\n', ' ');
        if (node.isVisibleToUser() && (prefix ? description.startsWith(label) : description.equals(label))) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = walkDescription(node.getChild(i), label, prefix);
            if (found != null) return found;
        }
        return null;
    }
    private AccessibilityNodeInfo findDescription(String label, boolean prefix) {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !"com.example.offlineime".contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo node = walkDescription(root, label, prefix);
            if (node != null) return node;
        }
        return null;
    }
    private AccessibilityNodeInfo waitKey(String label) {
        long until = SystemClock.uptimeMillis() + 7000;
        do {
            AccessibilityNodeInfo node = findDescription(label, false);
            if (node == null) node = findDescription(label + "，", true);
            if (node != null) return node;
            pause(70);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing visible keyboard key: " + label);
    }
    private void awaitKey(String label) { waitKey(label); }
    private boolean hasKey(String label) {
        return findDescription(label, false) != null || findDescription(label + "，", true) != null;
    }
    private Rect bounds(String label) {
        Rect result = new Rect();
        AccessibilityNodeInfo node = findDescription(label, false);
        if (node == null) node = findDescription(label + "，", true);
        if (node == null) node = waitNode(label, false);
        node.getBoundsInScreen(result);
        return result;
    }
    private Rect boundsPrefix(String label) { Rect r = new Rect(); waitNode(label, true).getBoundsInScreen(r); return r; }
    private void click(String label) { clickNode(waitNode(label, false)); }
    private void clickDialog(String label) {
        long until = SystemClock.uptimeMillis() + 7000;
        do {
            for (AccessibilityWindowInfo window : ui.getWindows()) {
                if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null || !"com.example.offlineime".contentEquals(root.getPackageName())) continue;
                AccessibilityNodeInfo node = walk(root, label, false);
                if (node != null) { Rect target = new Rect(); node.getBoundsInScreen(target); touch(target, 25, 260); return; }
            }
            pause(70);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing application menu/dialog item: " + label);
    }
    private boolean appHasPrefix(String label) { return findApp(label, true) != null; }
    private void awaitApp(String label) { waitAppNode(label, false); }
    private void clickApp(String label) { clickAppNode(waitAppNode(label, false)); }
    private void clickAppPrefix(String label) { clickAppNode(waitAppNode(label, true)); }
    private AccessibilityNodeInfo waitAppNode(String label, boolean prefix) {
        long until = SystemClock.elapsedRealtime() + 7000;
        do {
            AccessibilityNodeInfo node = findApp(label, prefix);
            if (node != null) return node;
            pause(70);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("Missing application control: " + label);
    }
    private AccessibilityNodeInfo findApp(String label, boolean prefix) {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || !"com.example.offlineime".contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo node = walkDescription(root, label, prefix);
            if (node == null) node = walk(root, label, prefix);
            if (node != null) return node;
        }
        return null;
    }
    private void clickAppNode(AccessibilityNodeInfo node) {
        if (!node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Rect target = new Rect(); node.getBoundsInScreen(target); touch(target, 25, 250);
        } else { actions++; pause(250); }
    }
    private AccessibilityNodeInfo editorMenuItem(String description) {
        // PopupWindow can be a separate application sub-window on Android.
        long until = SystemClock.uptimeMillis() + 5000;
        do {
            for (AccessibilityWindowInfo window : ui.getWindows()) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null || !"com.example.offlineime".contentEquals(root.getPackageName())
                        || walk(root, "更多文本操作", false) == null) continue;
                AccessibilityNodeInfo item = walkDescription(root, description, false);
                if (item != null && item.isClickable()) return item;
            }
            pause(80);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing editor menu action: " + description);
    }
    private void clickPrefix(String label) { clickNode(waitNode(label, true)); }
    private void longClickPrefix(String label) {
        AccessibilityNodeInfo node = waitNode(label, true);
        if (!node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
            throw new AssertionError("IME control did not accept accessibility long click: " + label);
        actions++; pause(300);
    }
    private void clickNode(AccessibilityNodeInfo node) {
        if (!node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw new AssertionError("IME control did not accept accessibility click: " + node.getContentDescription());
        actions++; pause(260);
    }
    private void tap(String label) { touch(bounds(label), 25, 160); }
    private void tapPrefix(String label) { Rect r = new Rect(); waitNode(label, true).getBoundsInScreen(r); touch(r, 25, 200); }
    private void touch(Rect r, long hold, long settle) {
        long down = SystemClock.uptimeMillis();
        MotionEvent start = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0);
        start.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(start, true); start.recycle();
        pause(hold);
        MotionEvent end = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, r.centerX(), r.centerY(), 0);
        end.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(end, true); end.recycle(); actions++; pause(settle);
    }
    private void screenshot(String name) {
        try { Bitmap bitmap = ui.takeScreenshot(); if (bitmap == null) return; try (FileOutputStream stream = new FileOutputStream(new File(out, name + ".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream); } bitmap.recycle(); } catch (Exception ignored) {}
    }
    private void write(String name, String value) throws Exception { try (FileOutputStream stream = new FileOutputStream(new File(out, name))) { stream.write(value.getBytes(StandardCharsets.UTF_8)); } }
    private void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private void pause(long ms) { SystemClock.sleep(ms); }
    private void shell(String command) {
        try (android.os.ParcelFileDescriptor.AutoCloseInputStream stream =
                     new android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command))) {
            byte[] buffer = new byte[1024]; while (stream.read(buffer) != -1) { }
        } catch (Exception error) { throw new AssertionError(command, error); }
    }
}
