package local.hermes.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String NOTIFICATION_CHANNEL_EVENTS = "hermes_events";
    private static final int REQUEST_POST_NOTIFICATIONS = 4701;
    private static final int REQUEST_VOICE_INPUT = 4702;

    private boolean darkTheme;
    private int BG_TOP;
    private int BG_BOTTOM;
    private int SURFACE;
    private int SURFACE_2;
    private int TEXT;
    private int MUTED;
    private int DIM;
    private int ACCENT;
    private int ACCENT_END;
    private int ACCENT_2;
    private int WARNING;
    private int ERROR;
    private int LINE;
    private int FIELD_BG;
    private int STATUS_OK_BG;
    private int STATUS_WARN_BG;
    private int STATUS_ERROR_BG;
    private int USER_BUBBLE;
    private int USER_BUBBLE_LINE;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<JSONObject> history = new ArrayList<>();
    private final List<JSONObject> taskLog = new ArrayList<>();
    private final Deque<String> navigationStack = new ArrayDeque<>();

    private LinearLayout root;
    private LinearLayout content;
    private LinearLayout bottomNav;
    private LinearLayout fixedFooter;
    private ScrollView mainScroll;
    private LinearLayout messages;
    private ScrollView chatScroll;
    private TextView status;
    private TextView title;
    private TextView subtitle;
    private EditText input;
    private EditText baseUrlField;
    private EditText tokenField;
    private EditText modelField;
    private Button sendButton;
    private int screenVersion = 0;
    private int notificationSeq = 1000;
    private boolean restoringScreen = false;

    private String activeTab = "Home";
    private String currentBaseUrl = "";
    private String currentToken = "";
    private String currentModel = "gpt-5.4";
    private String currentChatSessionId = "";
    private String currentChatSessionTitle = "";
    private String chatDraft = "";
    private static final String LAN_FALLBACK_URL = "http://192.168.137.1:18764";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadSettings();
        loadTaskLog();
        initPalette();
        getWindow().setStatusBarColor(BG_TOP);
        getWindow().setNavigationBarColor(BG_TOP);
        getWindow().getDecorView().setSystemUiVisibility(darkTheme ? 0 :
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        createNotificationChannels();
        requestNotificationPermissionIfNeeded();
        scheduleSessionPolling();
        setContentView(buildShell());
        registerBackHandler();
        root.requestApplyInsets();
        openScreenFromIntent(getIntent());
        checkHealth();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openScreenFromIntent(intent);
    }

    @Override
    protected void onPause() {
        saveVisibleChatDraft();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        handleAppBack();
    }

    private void registerBackHandler() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    this::handleAppBack);
        }
    }

    private void handleAppBack() {
        if (bottomNav != null && bottomNav.getVisibility() == View.VISIBLE) {
            bottomNav.setVisibility(View.GONE);
            return;
        }
        if (!navigationStack.isEmpty()) {
            showScreenFromBack(navigationStack.pop());
            return;
        }
        if (!"Home".equals(activeTab)) {
            showScreenFromBack("Home");
            return;
        }
        setStatus("главная", MUTED);
    }

    private void openScreenFromIntent(Intent intent) {
        String screen = intent == null ? "" : intent.getStringExtra("screen");
        if ("chat".equals(screen)) {
            showChat();
        } else if ("control".equals(screen)) {
            showControl();
        } else if ("tasks".equals(screen)) {
            showTasks();
        } else if ("files".equals(screen)) {
            showFiles();
        } else if ("clipboard".equals(screen)) {
            showClipboard();
        } else if ("agents".equals(screen)) {
            showAgents();
        } else if ("kanban".equals(screen)) {
            showKanban();
        } else {
            showHome();
        }
    }

    private void showScreenFromBack(String screen) {
        restoringScreen = true;
        try {
            if ("Chat".equals(screen)) {
                showChat();
            } else if ("Sessions".equals(screen)) {
                showSessions();
            } else if ("Control".equals(screen)) {
                showControl();
            } else if ("Sections".equals(screen)) {
                showSections();
            } else if ("Kanban".equals(screen)) {
                showKanban();
            } else {
                showHome();
            }
        } finally {
            restoringScreen = false;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_VOICE_INPUT || resultCode != RESULT_OK || data == null) return;
        ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (results == null || results.isEmpty()) return;
        String text = results.get(0);
        if (input == null) showChat();
        if (input != null) {
            input.setText(text);
            input.setSelection(input.getText().length());
        }
    }

    private void initPalette() {
        darkTheme = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (darkTheme) {
            BG_TOP = Color.rgb(12, 18, 28);
            BG_BOTTOM = Color.rgb(18, 28, 42);
            SURFACE = Color.rgb(25, 35, 50);
            SURFACE_2 = Color.rgb(31, 44, 62);
            TEXT = Color.rgb(237, 243, 252);
            MUTED = Color.rgb(172, 184, 202);
            DIM = Color.rgb(117, 131, 151);
            ACCENT = Color.rgb(86, 129, 255);
            ACCENT_END = Color.rgb(133, 96, 255);
            ACCENT_2 = Color.rgb(255, 139, 101);
            WARNING = Color.rgb(238, 171, 65);
            ERROR = Color.rgb(255, 101, 121);
            LINE = Color.rgb(56, 72, 96);
            FIELD_BG = Color.rgb(19, 28, 42);
            STATUS_OK_BG = Color.rgb(28, 50, 72);
            STATUS_WARN_BG = Color.rgb(65, 52, 26);
            STATUS_ERROR_BG = Color.rgb(70, 32, 40);
            USER_BUBBLE = Color.rgb(36, 56, 92);
            USER_BUBBLE_LINE = Color.rgb(80, 112, 174);
        } else {
            BG_TOP = Color.rgb(248, 242, 232);
            BG_BOTTOM = Color.rgb(229, 238, 246);
            SURFACE = Color.rgb(255, 253, 248);
            SURFACE_2 = Color.rgb(240, 246, 252);
            TEXT = Color.rgb(24, 35, 50);
            MUTED = Color.rgb(91, 105, 123);
            DIM = Color.rgb(143, 154, 170);
            ACCENT = Color.rgb(34, 94, 255);
            ACCENT_END = Color.rgb(108, 83, 255);
            ACCENT_2 = Color.rgb(255, 111, 72);
            WARNING = Color.rgb(214, 132, 18);
            ERROR = Color.rgb(211, 55, 75);
            LINE = Color.rgb(211, 222, 235);
            FIELD_BG = Color.WHITE;
            STATUS_OK_BG = Color.rgb(235, 242, 255);
            STATUS_WARN_BG = Color.rgb(255, 246, 225);
            STATUS_ERROR_BG = Color.rgb(255, 237, 239);
            USER_BUBBLE = Color.rgb(225, 234, 255);
            USER_BUBBLE_LINE = Color.rgb(178, 197, 255);
        }
    }

    private View buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));
        root.setBackground(gradient(BG_TOP, BG_BOTTOM, 0));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(
                    dp(16),
                    insets.getSystemWindowInsetTop() + dp(14),
                    dp(16),
                    insets.getSystemWindowInsetBottom() + dp(10)
            );
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        headerLp.setMargins(0, 0, 0, dp(12));
        root.addView(header, headerLp);

        Button menuButton = ghostButton("☰");
        menuButton.setTextSize(20);
        menuButton.setAllCaps(false);
        menuButton.setOnClickListener(v -> toggleSideNav());
        LinearLayout.LayoutParams menuLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        menuLp.setMargins(0, 0, dp(10), 0);
        header.addView(menuButton, menuLp);

        TextView mark = label("⚡", 22, Color.WHITE, Typeface.BOLD);
        mark.setGravity(Gravity.CENTER);
        mark.setRotation(-8f);
        mark.setBackground(gradient(ACCENT_2, ACCENT_END, dp(18)));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(12), 0, 0, 0);
        header.addView(heading, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        title = label("Hermes Mobile", 25, TEXT, Typeface.BOLD);
        heading.addView(title);
        subtitle = label("Удалённый центр управления", 13, MUTED, Typeface.NORMAL);
        heading.addView(subtitle);

        status = label("проверка", 12, ACCENT, Typeface.BOLD);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(10), dp(7), dp(10), dp(7));
        status.setBackground(round(STATUS_OK_BG, dp(18), LINE, 1));
        status.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        statusLp.setMargins(dp(8), 0, 0, 0);
        header.addView(status, statusLp);

        FrameLayout workspace = new FrameLayout(this);
        root.addView(workspace, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        workspace.addView(body, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        mainScroll = new ScrollView(this);
        mainScroll.setFillViewport(false);
        mainScroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(10), 0, dp(22));
        content.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        content.setDividerDrawable(verticalSpace(12));
        mainScroll.addView(content);
        body.addView(mainScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        fixedFooter = new LinearLayout(this);
        fixedFooter.setOrientation(LinearLayout.VERTICAL);
        fixedFooter.setVisibility(View.GONE);
        body.addView(fixedFooter, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.VERTICAL);
        bottomNav.setPadding(dp(12), dp(12), dp(12), dp(12));
        bottomNav.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        bottomNav.setDividerDrawable(verticalSpace(10));
        bottomNav.setVisibility(View.GONE);
        bottomNav.setBackground(round(SURFACE, dp(28), LINE, 1));
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(
                dp(244), FrameLayout.LayoutParams.MATCH_PARENT);
        navLp.gravity = Gravity.START;
        workspace.addView(bottomNav, navLp);

        addBottomTab("Home", "Главная", v -> showHome());
        addBottomTab("Chat", "Чат", v -> showChat());
        addBottomTab("Sessions", "Сессии", v -> showSessions());
        addBottomTab("Control", "Пульт", v -> showControl());
        addBottomTab("Kanban", "Kanban", v -> showKanban());
        addBottomTab("Sections", "Ещё", v -> showSections());

        return root;
    }

    private void addBottomTab(String key, String text, View.OnClickListener listener) {
        TextView tab = label(text, 11, MUTED, Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setIncludeFontPadding(false);
        tab.setPadding(dp(14), dp(13), dp(14), dp(13));
        tab.setOnClickListener(listener);
        tab.setTag(key);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 0);
        bottomNav.addView(tab, lp);
    }

    private void selectTab(String key) {
        if (!restoringScreen && activeTab != null && !activeTab.equals(key)) {
            navigationStack.push(activeTab);
        }
        activeTab = key;
        for (int i = 0; i < bottomNav.getChildCount(); i++) {
            TextView tab = (TextView) bottomNav.getChildAt(i);
            boolean selected = key.equals(tab.getTag());
            tab.setTextColor(selected ? Color.WHITE : MUTED);
            tab.setBackground(selected ? gradient(ACCENT, ACCENT_END, dp(20)) : transparent());
        }
        bottomNav.setVisibility(View.GONE);
    }

    private void toggleSideNav() {
        if (bottomNav == null) return;
        boolean show = bottomNav.getVisibility() != View.VISIBLE;
        bottomNav.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) bottomNav.bringToFront();
    }

    private void showHome() {
        selectTab("Home");
        setHeading("Главная", "Быстрый доступ к работе с Hermes");
        clearContent();
        if (!hasConnectionProfile()) {
            addConnectionForm("Подключи свой Hermes", "Укажи публичный HTTPS URL Hermes Mobile API и токен доступа. После этого этот же APK сможет работать с любым Hermes у любого пользователя.", true);
            return;
        }
        addHomeActions();
        addLoadingCard("Последние диалоги", "Загружаю сессии...");
        fetchJson("/mobile/sessions?limit=8", this::renderHomeSessions);
    }

    private void addHomeWorkspace() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panel.setBackground(gradient(SURFACE, SURFACE_2, dp(28)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(18), 0, dp(12));
        content.addView(panel, lp);

        TextView label = label("РАБОЧИЙ ЦЕНТР", 11, ACCENT_2, Typeface.BOLD);
        label.setLetterSpacing(0.12f);
        panel.addView(label);

        TextView headline = label("Что сделать с Hermes?", 24, TEXT, Typeface.BOLD);
        headline.setPadding(0, dp(6), 0, dp(4));
        panel.addView(headline);

        TextView copy = label("Напиши задачу, вернись к диалогу или отправь команду на ПК. Всё важное доступно с первого экрана.", 14, MUTED, Typeface.NORMAL);
        panel.addView(copy);
    }

    private void addHomeActions() {
        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setPadding(0, dp(8), 0, 0);
        content.addView(firstRow);
        addToolButton(firstRow, "Написать Hermes", v -> showChat());
        addToolButton(firstRow, "Продолжить диалог", v -> showSessions());

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setPadding(0, dp(8), 0, 0);
        content.addView(secondRow);
        addToolButton(secondRow, "Команды ПК", v -> showControl());
        addToolButton(secondRow, "Kanban", v -> showKanban());

        LinearLayout thirdRow = new LinearLayout(this);
        thirdRow.setOrientation(LinearLayout.HORIZONTAL);
        thirdRow.setPadding(0, dp(8), 0, 0);
        content.addView(thirdRow);
        addToolButton(thirdRow, "Настройки", v -> showSettings());
        addToolButton(thirdRow, "Задачи", v -> showTasks());
    }

    private void addHomeReturnButtons() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        content.addView(row);
        addToolButton(row, "На главную", v -> showHome());
        addToolButton(row, "Мониторинг", v -> showMonitor());
    }

    private void showChat() {
        selectTab("Chat");
        setHeading("Чат", currentChatSessionTitle.isEmpty()
                ? "Hermes на связи через публичный канал"
                : currentChatSessionTitle);
        clearContent();

        addChatMetaStrip();

        messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(0, dp(8), 0, dp(18));
        messages.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        messages.setDividerDrawable(verticalSpace(10));
        content.addView(messages, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        chatScroll = mainScroll;

        if (history.isEmpty()) {
            addSystem("Напиши задачу, команду для Windows или вопрос по текущей работе.");
        } else {
            for (JSONObject item : history) {
                addBubble(roleTitle(item.optString("role")), item.optString("content"), "user".equals(item.optString("role")));
            }
        }

        LinearLayout composerShell = new LinearLayout(this);
        composerShell.setOrientation(LinearLayout.VERTICAL);
        composerShell.setPadding(dp(10), dp(8), dp(10), dp(10));
        composerShell.setBackground(round(FIELD_BG, dp(28), LINE, 1));
        fixedFooter.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams composerShellLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        composerShellLp.setMargins(0, dp(8), 0, dp(8));
        fixedFooter.addView(composerShell, composerShellLp);

        HorizontalScrollView quickScroller = new HorizontalScrollView(this);
        quickScroller.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickScroller.addView(quickRow);
        composerShell.addView(quickScroller);
        addChatQuickChip(quickRow, "Новый", v -> resetChatConversation());

        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams composerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        composerLp.setMargins(0, dp(8), 0, 0);
        composerShell.addView(composer, composerLp);

        Button plus = ghostButton("+");
        plus.setTextSize(18);
        plus.setAllCaps(false);
        plus.setOnClickListener(v -> toggleSideNav());
        LinearLayout.LayoutParams plusLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        plusLp.setMargins(0, 0, dp(8), 0);
        composer.addView(plus, plusLp);

        input = field("Сообщение", chatDraft, true);
        input.setSingleLine(false);
        input.setMinLines(1);
        input.setMaxLines(4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setBackground(round(SURFACE, dp(22), LINE, 1));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        inputLp.setMargins(0, 0, dp(8), 0);
        composer.addView(input, inputLp);

        Button voice = ghostButton("🎙");
        voice.setAllCaps(false);
        voice.setOnClickListener(v -> startVoiceInput());
        LinearLayout.LayoutParams voiceLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        voiceLp.setMargins(0, 0, dp(8), 0);
        composer.addView(voice, voiceLp);

        sendButton = accentButton("↑");
        sendButton.setTextSize(20);
        sendButton.setAllCaps(false);
        sendButton.setOnClickListener(v -> sendMessage());
        composer.addView(sendButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private void addChatMetaStrip() {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, dp(4));
        scroller.addView(row);

        addChatChip(row, currentModel, false, null);
        addChatChip(row, shortUrl(), false, null);
        if (!currentChatSessionTitle.isEmpty()) {
            addChatChip(row, currentChatSessionTitle, true, null);
        }

        content.addView(scroller, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void addChatChip(LinearLayout row, String text, boolean accent, View.OnClickListener listener) {
        TextView chip = label(text == null || text.isEmpty() ? "Hermes" : text, 12,
                accent ? Color.WHITE : MUTED, Typeface.BOLD);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(12), dp(8), dp(12), dp(8));
        chip.setBackground(accent ? gradient(ACCENT, ACCENT_END, dp(18)) : round(FIELD_BG, dp(18), LINE, 1));
        if (listener != null) {
            chip.setOnClickListener(listener);
            chip.setClickable(true);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(8), 0);
        row.addView(chip, lp);
    }

    private void addChatQuickChip(LinearLayout row, String text, View.OnClickListener listener) {
        addChatChip(row, text, false, listener);
    }

    private void resetChatConversation() {
        currentChatSessionId = "";
        currentChatSessionTitle = "";
        chatDraft = "";
        history.clear();
        saveChatState();
        showChat();
    }

    private void showSessions() {
        selectTab("Sessions");
        setHeading("Сессии", "Зеркало диалогов Telegram, API и Desktop");
        clearContent();
        addLoadingCard("Сессии", "Загружаю список диалогов...");
        fetchJson("/mobile/sessions?limit=30", this::renderSessions);
    }

    private void showChannels() {
        selectTab("Sections");
        setHeading("Каналы", "Подключённые платформы и контакты");
        clearContent();
        addLoadingCard("Каналы", "Загружаю подключённые платформы...");
        fetchJson("/mobile/channels", this::renderChannels);
    }

    private void showMonitor() {
        selectTab("Sections");
        setHeading("Мониторинг", "Единое место для статусов и диагностики");
        clearContent();
        addLoadingCard("Мониторинг", "Загружаю системные данные...");
        loadMonitor();
    }

    private void loadMonitor() {
        setStatus("загрузка", MUTED);
        int requestVersion = screenVersion;
        io.execute(() -> {
            try {
                JSONObject bundle = new JSONObject();
                bundle.put("status", new JSONObject(request("GET", endpoint("/mobile/status"), null)));
                bundle.put("diagnostics", new JSONObject(request("GET", endpoint("/mobile/diagnostics"), null)));
                bundle.put("mcp", new JSONObject(request("GET", endpoint("/mobile/mcp"), null)));
                if (requestVersion != screenVersion) return;
                renderMonitorBundle(bundle);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    removeLoadingCards();
                    addCard("Мониторинг недоступен", e.getMessage(), ERROR);
                });
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void showMcpDiagnostics() {
        selectTab("Sections");
        setHeading("MCP", "Техническая диагностика инструментальных серверов");
        clearContent();
        addLoadingCard("MCP", "Загружаю список MCP...");
        fetchJson("/mobile/mcp", this::renderMcp);
    }

    private void showControlActions() {
        selectTab("Sections");
        setHeading("Действия", "Разрешённые команды для телефона");
        clearContent();
        addLoadingCard("Действия", "Загружаю каталог команд...");
        fetchJson("/mobile/control/actions", this::renderControlActions);
    }

    private void showTasks() {
        selectTab("Sections");
        setHeading("Задачи", "Очередь действий и live-лог Hermes");
        clearContent();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        content.addView(row);
        addToolButton(row, "Обновить", v -> showTasks());
        addToolButton(row, "Очистить завершённые", v -> {
            clearCompletedTasks();
            showTasks();
        });

        if (taskLog.isEmpty()) {
            addCard("Задач пока нет", "Здесь появятся запросы в чат, Windows-команды, действия пульта и их live-лог.", ACCENT_2);
            return;
        }

        for (JSONObject task : taskLog) {
            String status = task.optString("status", "running");
            int accent = "failed".equals(status) ? ERROR : "done".equals(status) ? ACCENT : WARNING;
            String details = task.optString("detail", "");
            StringBuilder body = new StringBuilder();
            body.append("Статус: ").append(translateTaskStatus(status));
            body.append("\nТип: ").append(task.optString("kind", "task"));
            if (!details.isEmpty()) body.append("\n").append(details);
            JSONArray events = task.optJSONArray("events");
            if (events != null && events.length() > 0) {
                body.append("\n\nLive-лог:");
                int start = Math.max(0, events.length() - 4);
                for (int i = start; i < events.length(); i++) {
                    body.append("\n- ").append(events.optString(i));
                }
            }
            addCard(task.optString("title", "Задача"), body.toString(), accent);
        }
    }

    private void showKanban() {
        selectTab("Kanban");
        setHeading("Kanban", "Доски задач Hermes в Obsidian");
        clearContent();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        content.addView(row);
        addToolButton(row, "Обновить", v -> showKanban());
        addToolButton(row, "Новая доска", v -> createKanbanBoardDialog());

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setPadding(0, dp(8), 0, 0);
        content.addView(secondRow);
        addToolButton(secondRow, "Standup", v -> runKanbanRitual("standup"));
        addToolButton(secondRow, "Review", v -> runKanbanRitual("review"));

        addLoadingCard("Kanban", "Загружаю доски Obsidian...");
        fetchJson("/mobile/kanban", this::renderKanban);
    }

    private void createKanbanBoardDialog() {
        EditText titleInput = field("Название доски", "Hermes Inbox " + java.time.LocalDate.now(), false);
        int pad = dp(18);
        titleInput.setPadding(pad, dp(10), pad, dp(10));
        new AlertDialog.Builder(this)
                .setTitle("Новая Kanban-доска")
                .setMessage("Доска будет создана в Obsidian vault HermesKanbanVault.")
                .setView(titleInput)
                .setPositiveButton("Создать", (dialog, which) -> {
                    String boardTitle = titleInput.getText().toString().trim();
                    if (boardTitle.isEmpty()) boardTitle = "Hermes Inbox " + System.currentTimeMillis();
                    createKanbanBoard(boardTitle);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void createKanbanBoard(String boardTitle) {
        setStatus("создаю", WARNING);
        int requestVersion = screenVersion;
        JSONObject payload = new JSONObject();
        try {
            payload.put("title", boardTitle);
            JSONArray columns = new JSONArray();
            columns.put("Backlog");
            columns.put("To Do");
            columns.put("In Progress");
            columns.put("Review");
            columns.put("Done");
            payload.put("columns", columns);
        } catch (Exception ignored) {
        }
        io.execute(() -> {
            try {
                request("POST", endpoint("/mobile/kanban/api/boards"), payload.toString());
                if (requestVersion != screenVersion) return;
                main.post(this::showKanban);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                if (requestVersion != screenVersion) return;
                main.post(() -> addCard("Не удалось создать доску", e.getMessage(), ERROR));
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void runKanbanRitual(String ritual) {
        setStatus("выполняю", WARNING);
        clearContent();
        addCard("Kanban " + ritual, "Запускаю ритуал Obsidian Kanban Bridge...", WARNING);
        int requestVersion = screenVersion;
        io.execute(() -> {
            try {
                String response = request("POST", endpoint("/mobile/kanban/api/ritual/" + ritual), "{}");
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard("Kanban " + ritual, summarizeKanbanRitual(response), ACCENT);
                    addHomeReturnButtons();
                });
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard("Ритуал не выполнен", e.getMessage(), ERROR);
                    addHomeReturnButtons();
                });
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void showClipboard() {
        selectTab("Sections");
        setHeading("Буфер", "Обмен текстом между телефоном и Windows");
        clearContent();

        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        String phoneText = "";
        if (clipboard != null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip() != null && clipboard.getPrimaryClip().getItemCount() > 0) {
            CharSequence text = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
            phoneText = text == null ? "" : text.toString();
        }

        addCard("Буфер телефона", phoneText.isEmpty() ? "Пусто или недоступно." : shortenNotification(phoneText, 500), ACCENT_2);
        EditText clipboardField = field("Текст для Windows", phoneText, true);
        clipboardField.setMinLines(3);
        clipboardField.setMaxLines(8);
        content.addView(clipboardField);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        content.addView(row);
        addToolButton(row, "В Windows", v -> sendClipboardToWindows(clipboardField.getText().toString()));
        addToolButton(row, "Из Windows", v -> fetchWindowsClipboard());
    }

    private void showFiles() {
        selectTab("Sections");
        setHeading("Файлы", "HermesWorkspace на Windows");
        clearContent();
        addLoadingCard("Файлы", "Загружаю список файлов рабочего пространства...");
        fetchJson("/mobile/files", this::renderFiles);
    }

    private void showAgents() {
        selectTab("Sections");
        setHeading("Агенты", "Команда Hermes и назначенные модели");
        clearContent();
        addLoadingCard("Агенты", "Загружаю состав из конфигурации Hermes...");
        fetchJson("/mobile/agents", this::renderAgents);
    }

    private void renderKanban(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject bridge = json.optJSONObject("bridge");
                JSONObject boardsObj = json.optJSONObject("boards");
                JSONObject blockedObj = json.optJSONObject("blocked");
                JSONObject overdueObj = json.optJSONObject("overdue");
                JSONArray boards = boardsObj == null ? null : boardsObj.optJSONArray("boards");
                JSONArray blocked = blockedObj == null ? null : blockedObj.optJSONArray("cards");
                JSONArray overdue = overdueObj == null ? null : overdueObj.optJSONArray("cards");
                boolean bridgeOk = bridge != null && bridge.optBoolean("ok");

                addMetricGrid(new String[][]{
                        {"Bridge", bridgeOk ? "онлайн" : "офлайн"},
                        {"Доски", String.valueOf(boards == null ? 0 : boards.length())},
                        {"Blocked", String.valueOf(blocked == null ? 0 : blocked.length())},
                        {"Overdue", String.valueOf(overdue == null ? 0 : overdue.length())}
                });

                if (!bridgeOk) {
                    addCard("Kanban Bridge недоступен",
                            bridge == null ? "Obsidian не ответил. Открой HermesKanbanVault и включи Hermes Kanban Bridge." : bridge.optString("error", bridge.toString()),
                            ERROR);
                    addCard("Что проверить", "На ПК должен быть открыт Obsidian vault HermesKanbanVault. Hermes Kanban Bridge должен отвечать на localhost:27124.", WARNING);
                    return;
                }

                addCard("Obsidian vault", "HermesKanbanVault\nREST: " + json.optString("origin", "http://127.0.0.1:27124"), ACCENT);

                if (boards == null || boards.length() == 0) {
                    addCard("Досок пока нет", "Создай новую доску или добавь Markdown Kanban-файл в папку Kanban Obsidian vault.", WARNING);
                } else {
                    addSectionTitle("Доски");
                    for (int i = 0; i < boards.length(); i++) {
                        JSONObject board = boards.optJSONObject(i);
                        if (board == null) continue;
                        addKanbanBoardCard(board);
                    }
                }

                addSectionTitle("Фокус");
                renderKanbanCards("Blocked", blocked, "Блокеров нет.", WARNING);
                renderKanbanCards("Overdue", overdue, "Просроченных карточек нет.", ACCENT_2);
            } catch (Exception e) {
                renderRaw("Kanban", body);
            }
        });
    }

    private void addKanbanBoardCard(JSONObject board) {
        String id = board.optString("id", board.optString("path", ""));
        String title = board.optString("title", id.isEmpty() ? "Kanban board" : id);
        String detail = "Карточек: " + board.optInt("cardCount", 0) + "\n" + board.optString("path", id) + "\nНажми, чтобы открыть.";
        LinearLayout card = addCard(title, detail, ACCENT);
        card.setOnClickListener(v -> openKanbanBoard(id, title));
    }

    private void renderKanbanCards(String title, JSONArray cards, String emptyText, int accent) {
        if (cards == null || cards.length() == 0) {
            addCard(title, emptyText, accent);
            return;
        }
        for (int i = 0; i < Math.min(cards.length(), 8); i++) {
            JSONObject card = cards.optJSONObject(i);
            if (card == null) continue;
            String text = card.optString("title", card.optString("text", "Карточка"));
            String detail = card.optString("boardTitle", card.optString("boardId", "Kanban"));
            String column = card.optString("column", "");
            if (!column.isEmpty()) detail += "\nКолонка: " + column;
            addCard(title + ": " + text, detail, accent);
        }
    }

    private void openKanbanBoard(String boardId, String boardTitle) {
        if (boardId == null || boardId.isEmpty()) return;
        setHeading(boardTitle, "Kanban-доска Obsidian");
        clearContent();
        addLoadingCard(boardTitle, "Загружаю карточки доски...");
        fetchJson("/mobile/kanban/api/boards/" + encodePathSegment(boardId), body -> main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject board = json.optJSONObject("board");
                if (board == null) {
                    addCard(boardTitle, json.optString("error", "Доска не найдена."), WARNING);
                    addHomeReturnButtons();
                    return;
                }
                addCard(board.optString("title", boardTitle), "Путь: " + board.optString("path", boardId), ACCENT);
                JSONArray columns = board.optJSONArray("columns");
                JSONArray cards = board.optJSONArray("cards");
                if (columns != null) {
                    addCard("Колонки", joinArray(columns), ACCENT_2);
                }
                if (cards == null || cards.length() == 0) {
                    addCard("Карточек нет", "Доска открыта, но карточки пока не найдены.", WARNING);
                } else {
                    for (int i = 0; i < Math.min(cards.length(), 30); i++) {
                        JSONObject item = cards.optJSONObject(i);
                        if (item == null) continue;
                        addCard(item.optString("text", item.optString("title", "Карточка")),
                                "Колонка: " + item.optString("column", "") + "\nID: " + item.optString("id", ""),
                                ACCENT_2);
                    }
                }
                addHomeReturnButtons();
            } catch (Exception e) {
                renderRaw(boardTitle, body);
            }
        }));
    }

    private void renderAgents(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray agents = new JSONObject(body).optJSONArray("agents");
                if (agents == null || agents.length() == 0) {
                    addCard("Агенты не найдены", "В config.yaml не найден список agents.list.", WARNING);
                    return;
                }
                addCard("Команда Hermes", "Найдено агентов: " + agents.length() + ". Hermes остаётся оркестратором и руководит делегацией.", ACCENT);
                for (int i = 0; i < agents.length(); i++) {
                    JSONObject agent = agents.optJSONObject(i);
                    if (agent == null) continue;
                    String text = "Роль: " + agent.optString("role", "") + "\n"
                            + "Провайдер: " + agent.optString("provider", "") + "\n"
                            + "Модель: " + agent.optString("model", "") + "\n"
                            + "MCP: " + joinArray(agent.optJSONArray("mcpServers"));
                    LinearLayout card = addCard(agent.optString("name", agent.optString("id", "agent")), text, "hermes".equals(agent.optString("id")) ? ACCENT : ACCENT_2);
                    card.setOnClickListener(v -> {
                        showChat();
                        if (input != null) {
                            input.setText("Hermes, подключи к задаче агента " + agent.optString("name") + " и действуй как оркестратор.");
                            input.setSelection(input.getText().length());
                        }
                    });
                }
            } catch (Exception e) {
                renderRaw("Агенты", body);
            }
        });
    }

    private void renderFiles(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                addCard("Рабочая папка", json.optString("root", "HermesWorkspace"), ACCENT);
                JSONArray items = json.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    addCard("Файлов нет", "В HermesWorkspace пока ничего не найдено.", WARNING);
                    return;
                }
                for (int i = 0; i < Math.min(items.length(), 35); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item == null) continue;
                    String type = item.optString("type", "file");
                    String itemPath = item.optString("path", item.optString("name", ""));
                    LinearLayout card = addCard(
                            ("directory".equals(type) ? "Папка: " : "Файл: ") + item.optString("name", itemPath),
                            itemPath + "\nРазмер: " + item.optLong("size") + " байт\nИзменён: " + item.optString("modifiedAt", ""),
                            "directory".equals(type) ? ACCENT_2 : ACCENT
                    );
                    if (!"directory".equals(type)) {
                        card.setOnClickListener(v -> openWorkspaceFile(itemPath));
                    }
                }
            } catch (Exception e) {
                renderRaw("Файлы", body);
            }
        });
    }

    private void openWorkspaceFile(String path) {
        setHeading("Файл", path);
        clearContent();
        addLoadingCard("Файл", "Загружаю содержимое...");
        fetchJson("/mobile/files/read?path=" + encodePathSegment(path), body -> main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                if (json.has("error")) {
                    addCard("Файл не открыт", json.optString("error"), WARNING);
                } else {
                    addCard(json.optString("path", path), json.optString("content", ""), ACCENT);
                }
                addHomeReturnButtons();
            } catch (Exception e) {
                renderRaw("Файл", body);
            }
        }));
    }

    private void showSkills() {
        selectTab("Sections");
        setHeading("Навыки", "Подключённые возможности Hermes");
        clearContent();
        addLoadingCard("Навыки", "Загружаю список навыков...");
        fetchJson("/mobile/catalog", body -> renderCatalogList(body, "skills", "Навык"));
    }

    private void showTools() {
        selectTab("Sections");
        setHeading("Инструменты", "Наборы инструментов, MCP и рабочие возможности");
        clearContent();
        addLoadingCard("Инструменты", "Загружаю инструменты...");
        fetchJson("/mobile/catalog", this::renderTools);
    }

    private void showMemory() {
        selectTab("Sections");
        setHeading("Память", "Профиль, правила и рабочая среда");
        clearContent();
        addLoadingCard("Память", "Загружаю настройки памяти...");
        fetchJson("/mobile/catalog", this::renderMemory);
    }

    private void showSections() {
        selectTab("Sections");
        setHeading("Ещё", "Настройки и расширенные функции");
        clearContent();

        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setPadding(0, dp(8), 0, 0);
        content.addView(firstRow);
        addToolButton(firstRow, "Модели", v -> showModels());
        addToolButton(firstRow, "Каналы", v -> showChannels());

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setPadding(0, dp(8), 0, 0);
        content.addView(secondRow);
        addToolButton(secondRow, "Навыки", v -> showSkills());
        addToolButton(secondRow, "Инструменты", v -> showTools());

        LinearLayout thirdRow = new LinearLayout(this);
        thirdRow.setOrientation(LinearLayout.HORIZONTAL);
        thirdRow.setPadding(0, dp(8), 0, 0);
        content.addView(thirdRow);
        addToolButton(thirdRow, "Настройки", v -> showSettings());
        addToolButton(thirdRow, "Память", v -> showMemory());

        LinearLayout fourthRow = new LinearLayout(this);
        fourthRow.setOrientation(LinearLayout.HORIZONTAL);
        fourthRow.setPadding(0, dp(8), 0, 0);
        content.addView(fourthRow);
        addToolButton(fourthRow, "Мониторинг", v -> showMonitor());
        addToolButton(fourthRow, "Задачи", v -> showTasks());

        LinearLayout fifthRow = new LinearLayout(this);
        fifthRow.setOrientation(LinearLayout.HORIZONTAL);
        fifthRow.setPadding(0, dp(8), 0, 0);
        content.addView(fifthRow);
        addToolButton(fifthRow, "Файлы", v -> showFiles());
        addToolButton(fifthRow, "Буфер", v -> showClipboard());

        LinearLayout sixthRow = new LinearLayout(this);
        sixthRow.setOrientation(LinearLayout.HORIZONTAL);
        sixthRow.setPadding(0, dp(8), 0, 0);
        content.addView(sixthRow);
        addToolButton(sixthRow, "Агенты", v -> showAgents());
        addToolButton(sixthRow, "Kanban", v -> showKanban());

        addLoadingCard("Сводка", "Загружаю пользовательский каталог...");
        fetchJson("/mobile/catalog", this::renderSections);
    }

    private void addToolButton(LinearLayout row, String label, View.OnClickListener listener) {
        Button button = ghostButton(label);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(10), dp(8));
        row.addView(button, lp);
    }

    private void showControl() {
        selectTab("Control");
        setHeading("Пульт", "Команды для Hermes и Windows");
        clearContent();

        addSectionTitle("Готовые Windows-задачи");
        addPresetButton("Outlook: непрочитанные", "Проверь Outlook на Windows: найди непрочитанные письма во входящих, кратко перечисли отправителя, тему и время последних важных писем. Если Outlook закрыт, открой его через Windows-инструменты.");
        addPresetButton("Календарь Outlook сегодня", "Проверь календарь Outlook на сегодня: перечисли встречи, время, участников и ближайшее следующее событие. Используй Windows-инструменты, а не Linux.");
        addPresetButton("TrueConf: непрочитанные", "Проверь TrueConf на Windows: есть ли непрочитанные сообщения или пропущенные звонки. Кратко перечисли, от кого и что требует ответа.");
        addPresetButton("Открыть рабочие приложения", "Открой на Windows основной рабочий набор: Outlook, TrueConf, браузер и Hermes Desktop. Если что-то уже открыто, просто переключись или сообщи состояние.");
        addPresetButton("Проверить загрузки", "Проверь папку Загрузки на Windows: покажи последние новые файлы за сегодня и отметь подозрительные или крупные файлы.");
        addPresetButton("Состояние ПК", "Проверь Windows: заряд/питание, свободное место на дисках, загрузку CPU/RAM и основные активные окна. Дай короткую сводку.");
        addPresetButton("Активные окна", "Покажи список активных окон Windows и скажи, какое окно сейчас на переднем плане.");
        addPresetButton("Последние документы", "Найди последние изменённые документы пользователя за сегодня в Документах, Рабочем столе и Загрузках. Дай короткий список.");
        addPresetButton("OneDrive/синхронизация", "Проверь состояние OneDrive или других заметных синхронизаций Windows. Сообщи, есть ли ошибки синхронизации.");
        addPresetButton("Открыть папку Hermes", "Открой в Проводнике рабочую папку Hermes текущего пользователя. Если путь отличается, найди его в настройках Hermes и открой именно его.");

        addSectionTitle("Сервис Hermes");
        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setPadding(0, dp(8), 0, 0);
        content.addView(firstRow);
        addControlButton(firstRow, "Обновить", "refresh_status");
        addControlButton(firstRow, "Telegram", "reconnect_telegram");

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setPadding(0, dp(8), 0, 0);
        content.addView(secondRow);
        addControlButton(secondRow, "Шлюз", "restart_gateway");
        addControlButton(secondRow, "Открыть Desktop", "open_desktop");

        LinearLayout thirdRow = new LinearLayout(this);
        thirdRow.setOrientation(LinearLayout.HORIZONTAL);
        thirdRow.setPadding(0, dp(8), 0, 0);
        content.addView(thirdRow);
        addControlButton(thirdRow, "Перезапустить Desktop", "restart_desktop");
    }

    private void addControlButton(LinearLayout row, String label, String action) {
        Button button = "restart_desktop".equals(action) ? ghostButton(label) : accentButton(label);
        button.setOnClickListener(v -> performControlAction(action, label));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(10), dp(8));
        row.addView(button, lp);
    }

    private void addPresetButton(String label, String task) {
        Button button = ghostButton(label);
        button.setAllCaps(false);
        button.setOnClickListener(v -> runHermesWindowsTask(label, task));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(6));
        content.addView(button, lp);
    }

    private void runHermesWindowsTask(String title, String task) {
        setStatus("думаю", WARNING);
        clearContent();
        int requestVersion = screenVersion;
        String taskId = addTask(title, "windows", "Отправка Windows-задачи Hermes");
        addCard(title, "Отправляю Hermes готовую задачу для выполнения на Windows...", WARNING);
        io.execute(() -> {
            try {
                addTaskEvent(taskId, "Формирую запрос к Hermes");
                JSONArray messages = new JSONArray();
                messages.put(message("user", windowsTaskPrompt(task)));
                JSONObject payload = new JSONObject();
                payload.put("model", currentModel);
                payload.put("messages", messages);
                payload.put("stream", false);

                addTaskEvent(taskId, "Ожидаю ответ модели " + currentModel);
                String response = request("POST", endpoint("/v1/chat/completions"), payload.toString());
                JSONObject json = new JSONObject(response);
                String answer = json.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .optString("content", response);
                finishTask(taskId, true, answer);
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard(title, answer, ACCENT);
                    addHomeReturnButtons();
                });
                showHermesNotification("Windows-задача выполнена", title + "\n" + answer, false);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                finishTask(taskId, false, e.getMessage());
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard("Задача не выполнена", e.getMessage(), ERROR);
                    addHomeReturnButtons();
                });
                showHermesNotification("Windows-задача не выполнена", title + "\n" + e.getMessage(), true);
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void performControlAction(String action, String label) {
        if ("restart_desktop".equals(action)) {
            new AlertDialog.Builder(this)
                    .setTitle("Подтвердить действие")
                    .setMessage("Перезапустить Hermes Desktop на Windows? Открытые операции Desktop могут быть прерваны.")
                    .setPositiveButton("Перезапустить", (dialog, which) -> performControlActionConfirmed(action, label))
                    .setNegativeButton("Отмена", null)
                    .show();
            return;
        }
        performControlActionConfirmed(action, label);
    }

    private void performControlActionConfirmed(String action, String label) {
        setStatus("выполняю", WARNING);
        clearContent();
        int requestVersion = screenVersion;
        String taskId = addTask(label, "control", "Команда пульта: " + action);
        addCard(label, "Отправляю команду через защищённый публичный туннель...", WARNING);
        io.execute(() -> {
            try {
                addTaskEvent(taskId, "Отправляю команду в public proxy");
                JSONObject payload = new JSONObject();
                payload.put("action", action);
                String response = request("POST", endpoint("/mobile/control"), payload.toString());
                String summary = summarizeControlResult(response);
                finishTask(taskId, true, summary);
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard("Команда выполнена", summary, ACCENT);
                    addHomeReturnButtons();
                });
                showHermesNotification("Команда выполнена", label + "\n" + summary, false);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                finishTask(taskId, false, e.getMessage());
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    clearContent();
                    addCard("Команда не выполнена", e.getMessage(), ERROR);
                });
                showHermesNotification("Команда не выполнена", label + "\n" + e.getMessage(), true);
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void sendClipboardToWindows(String text) {
        String taskId = addTask("Буфер: телефон -> Windows", "clipboard", shortenNotification(text, 160));
        setStatus("выполняю", WARNING);
        io.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("text", text);
                request("POST", endpoint("/mobile/clipboard"), payload.toString());
                finishTask(taskId, true, "Текст отправлен в буфер Windows");
                main.post(() -> addCard("Буфер Windows обновлён", shortenNotification(text, 500), ACCENT));
                showHermesNotification("Буфер Windows обновлён", shortenNotification(text, 300), false);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                finishTask(taskId, false, e.getMessage());
                main.post(() -> addCard("Буфер не обновлён", e.getMessage(), ERROR));
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void fetchWindowsClipboard() {
        String taskId = addTask("Буфер: Windows -> телефон", "clipboard", "Чтение Windows clipboard");
        setStatus("загрузка", MUTED);
        io.execute(() -> {
            try {
                String response = request("GET", endpoint("/mobile/clipboard"), null);
                String text = new JSONObject(response).optString("text", "");
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Hermes Windows clipboard", text));
                }
                finishTask(taskId, true, "Текст скопирован в буфер телефона");
                main.post(() -> addCard("Скопировано из Windows", text.isEmpty() ? "Буфер Windows пуст." : shortenNotification(text, 500), ACCENT));
                showHermesNotification("Буфер телефона обновлён", shortenNotification(text, 300), false);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                finishTask(taskId, false, e.getMessage());
                main.post(() -> addCard("Буфер Windows недоступен", e.getMessage(), ERROR));
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void showSettings() {
        selectTab("Sections");
        setHeading("Настройки", "Подключение, токен и модель");
        clearContent();

        addConnectionForm("Профиль подключения", "Этот APK больше не привязан к конкретному Hermes. Любой пользователь вводит свой публичный URL и токен, а приложение сохраняет профиль локально на телефоне.", false);

        LinearLayout notifyRow = new LinearLayout(this);
        notifyRow.setOrientation(LinearLayout.HORIZONTAL);
        notifyRow.setPadding(0, dp(10), 0, 0);
        content.addView(notifyRow);

        Button notifications = ghostButton("Проверить уведомления");
        notifications.setAllCaps(false);
        notifications.setOnClickListener(v -> {
            requestNotificationPermissionIfNeeded();
            if (notificationsAllowed()) {
                showHermesNotification("Hermes Mobile", "Уведомления включены. Ответы и результаты команд будут приходить сюда.", false);
            } else {
                addCard("Уведомления выключены", "Разреши уведомления Hermes Mobile в настройках Android, иначе системные уведомления показываться не будут.", WARNING);
            }
        });
        notifyRow.addView(notifications, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        addCard("Уведомления", notificationsAllowed()
                ? "Включены. Будут приходить ответы Hermes, результаты Windows-задач и ошибки команд."
                : "Нужно разрешение Android. Нажми «Проверить уведомления» или включи уведомления в настройках приложения.",
                notificationsAllowed() ? ACCENT : WARNING);

        addCard("Фоновая проверка", "Android опрашивает Hermes примерно раз в 15 минут и уведомляет о новых сессиях. Это работает через публичный URL, без USB и без локальной сети.", ACCENT_2);

        addCard("Безопасность", "Публичный URL ведёт не напрямую в Hermes API, а в локальный прокси, который отклоняет запросы без токена доступа.", WARNING);
    }

    private void addConnectionForm(String cardTitle, String cardText, boolean firstRun) {
        addCard(cardTitle, cardText, firstRun ? WARNING : ACCENT_2);

        baseUrlField = field("Публичный URL Hermes, например https://hermes.example.com", currentBaseUrl, false);
        content.addView(baseUrlField);

        tokenField = field("Токен доступа", currentToken, false);
        content.addView(tokenField);

        modelField = field("Модель по умолчанию", currentModel, false);
        content.addView(modelField);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);
        content.addView(row);

        addToolButton(row, "Сохранить", v -> applyConnectionSettings(false));
        addToolButton(row, "Проверить", v -> applyConnectionSettings(true));

        if (firstRun) {
            addCard("Что нужно на стороне Hermes", "Сервер должен быть доступен с телефона по публичному HTTPS URL и отдавать Hermes Mobile API: /mobile/status, /mobile/sessions и /v1/chat/completions. Для твоей схемы это Cloudflare Tunnel + hermes-public-proxy.", ACCENT);
        }
    }

    private void applyConnectionSettings(boolean testAfterSave) {
        String previousUrl = currentBaseUrl;
        String previousToken = currentToken;
        currentBaseUrl = normalizedPublicUrl(baseUrlField == null ? "" : baseUrlField.getText().toString());
        currentToken = tokenField == null ? "" : tokenField.getText().toString().trim();
        currentModel = modelField == null ? currentModel : modelField.getText().toString().trim();
        if (currentModel.isEmpty()) currentModel = "gpt-5.4";

        if (!hasConnectionProfile()) {
            setStatus("не настроено", WARNING);
            addCard("URL не указан", "Вставь публичный адрес Hermes. Можно без https://, приложение добавит схему автоматически.", WARNING);
            return;
        }

        if (!currentBaseUrl.equals(previousUrl) || !currentToken.equals(previousToken)) {
            resetChatForNewServer();
        }

        saveSettings();
        scheduleSessionPolling();
        if (testAfterSave) {
            testConnectionProfile();
        } else {
            setStatus("сохранено", ACCENT);
        }
    }

    private void testConnectionProfile() {
        setStatus("проверка", MUTED);
        io.execute(() -> {
            try {
                request("GET", endpoint("/mobile/status"), null);
                setStatus("онлайн", ACCENT);
                main.post(() -> addCard("Подключение работает", shortUrl() + "\nТокен принят, Hermes Mobile API отвечает.", ACCENT));
            } catch (Exception e) {
                setStatus("ошибка", ERROR);
                main.post(() -> addCard("Подключение не прошло", e.getMessage(), ERROR));
            }
        });
    }

    private void resetChatForNewServer() {
        history.clear();
        currentChatSessionId = "";
        currentChatSessionTitle = "";
        chatDraft = "";
        getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE)
                .edit()
                .remove("chat_session_id")
                .remove("chat_session_title")
                .remove("chat_draft")
                .remove("chat_history")
                .remove(HermesPollReceiver.KEY_LAST_SESSION_ID)
                .apply();
    }

    private void addHero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(18));
        hero.setBackground(gradient(SURFACE, SURFACE_2, dp(30)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(18), 0, dp(12));
        content.addView(hero, lp);

        TextView eyebrow = label("МОБИЛЬНЫЙ HERMES", 11, ACCENT_2, Typeface.BOLD);
        eyebrow.setLetterSpacing(0.12f);
        hero.addView(eyebrow);

        TextView headline = label("Управление Hermes с телефона", 24, TEXT, Typeface.BOLD);
        headline.setPadding(0, dp(6), 0, dp(6));
        hero.addView(headline);

        TextView copy = label("Чат, сессии, модели, каналы и безопасные команды доступны через защищённый публичный туннель.", 14, MUTED, Typeface.NORMAL);
        hero.addView(copy);
    }

    private void addActionRail() {
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        scroller.addView(rail);
        content.addView(scroller);

        addRailButton(rail, "Пульт", v -> showControl());
        addRailButton(rail, "Разделы", v -> showSections());
        addRailButton(rail, "Gateway", v -> showGateway());
        addRailButton(rail, "Модели", v -> showModels());
        addRailButton(rail, "Обновить", v -> showHome());
    }

    private void addRailButton(LinearLayout rail, String text, View.OnClickListener listener) {
        Button button = ghostButton(text);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(10), dp(14));
        rail.addView(button, lp);
    }

    private void showGateway() {
        setHeading("Gateway", "Состояние Telegram и API");
        clearContent();
        addLoadingCard("Gateway", "Загружаю состояние gateway...");
        fetchJson("/mobile/gateway", this::renderGateway);
    }

    private void showModels() {
        setHeading("Модели", "Каталог моделей, доступных Hermes API");
        clearContent();
        addLoadingCard("Модели", "Загружаю список моделей...");
        fetchJson("/v1/models", this::renderModels);
    }

    private void loadDashboard() {
        addLoadingCard("Сводка", "Загружаю состояние Hermes...");
        fetchJson("/mobile/status", this::renderDashboard);
    }

    private void renderSections(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONArray models = json.optJSONArray("models");
                JSONArray skills = json.optJSONArray("skills");

                addMetricGrid(new String[][]{
                        {"Модели", String.valueOf(models == null ? 0 : models.length())},
                        {"Навыки", String.valueOf(skills == null ? 0 : skills.length())}
                });

                addCard("Рабочая среда", summarizeSettings(json.optJSONObject("settings")), ACCENT);
            } catch (Exception e) {
                renderRaw("Разделы", body);
            }
        });
    }

    private void renderControlStatus(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject state = json.optJSONObject("state");
                JSONObject gateway = state == null ? null : state.optJSONObject("gateway");
                JSONObject platforms = gateway == null ? null : gateway.optJSONObject("platforms");
                JSONObject sessionsObj = state == null ? null : state.optJSONObject("desktopSessions");
                JSONArray sessions = sessionsObj == null ? null : sessionsObj.optJSONArray("sessions");

                addMetricGrid(new String[][]{
                        {"Gateway", gateway == null ? "неизвестно" : translateState(gateway.optString("gateway_state", "unknown"))},
                        {"Telegram", platformState(platforms, "telegram")},
                        {"API", platformState(platforms, "api_server")},
                        {"Сессии", String.valueOf(sessions == null ? 0 : sessions.length())}
                });

                String updated = gateway == null ? "неизвестно" : gateway.optString("updated_at", "неизвестно");
                addCard("Что делать", "Если Telegram перестал отвечать, нажми Telegram или Gateway. Если завис Desktop UI, нажми перезапуск Desktop. Чат работает, пока API и tunnel онлайн.", ACCENT_2);
                addCard("Последнее обновление", updated + "\nПубличный адрес: " + shortUrl(), ACCENT);
            } catch (Exception e) {
                renderRaw("Состояние пульта", body);
            }
        });
    }

    private void renderChannels(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject platforms = json.optJSONObject("platforms");
                if (platforms == null) {
                    addCard("Каналов нет", "Каталог каналов пуст.", WARNING);
                    return;
                }
                addCard("Подключённые каналы", summarizeChannels(platforms), ACCENT);
                JSONArray names = platforms.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String name = names.optString(i);
                        addCard(name, platformValue(platforms, name), ACCENT_2);
                    }
                }
            } catch (Exception e) {
                renderRaw("Каналы", body);
            }
        });
    }

    private void renderMonitorBundle(JSONObject bundle) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject statusJson = bundle.optJSONObject("status");
                JSONObject state = statusJson == null ? null : statusJson.optJSONObject("state");
                JSONObject gateway = state == null ? null : state.optJSONObject("gateway");
                JSONObject platforms = gateway == null ? null : gateway.optJSONObject("platforms");
                JSONObject sessionsObj = state == null ? null : state.optJSONObject("desktopSessions");
                JSONArray sessions = sessionsObj == null ? null : sessionsObj.optJSONArray("sessions");

                addMetricGrid(new String[][]{
                        {"Gateway", gateway == null ? "неизвестно" : translateState(gateway.optString("gateway_state", "unknown"))},
                        {"Telegram", platformState(platforms, "telegram")},
                        {"API", platformState(platforms, "api_server")},
                        {"Сессии", String.valueOf(sessions == null ? 0 : sessions.length())}
                });

                JSONObject diagnostics = bundle.optJSONObject("diagnostics");
                JSONObject proxy = diagnostics == null ? null : diagnostics.optJSONObject("publicProxy");
                if (proxy != null) {
                    addCard("Публичный доступ", "Прокси: " + translateState(proxy.optString("status")) + "\nПорт: " + proxy.optInt("listenPort") + "\nHermes API: " + proxy.optString("hermesOrigin"), ACCENT);
                }

                JSONObject mcp = bundle.optJSONObject("mcp");
                JSONArray configured = mcp == null ? null : mcp.optJSONArray("configuredInCodex");
                addCard("MCP серверы", configured == null || configured.length() == 0 ? "Не найдены." : "Настроено: " + configured.length(), ACCENT_2);

                JSONArray files = diagnostics == null ? null : diagnostics.optJSONArray("stateFiles");
                if (files != null) {
                    addCard("Файлы состояния", summarizeStateFiles(files), WARNING);
                }

                Object processes = diagnostics == null ? null : diagnostics.opt("windowsProcesses");
                addCard("Процессы Windows", summarizeProcesses(processes), WARNING);
            } catch (Exception e) {
                addCard("Мониторинг", "Не удалось разобрать системные данные.", ERROR);
            }
        });
    }

    private void renderDiagnostics(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject proxy = json.optJSONObject("publicProxy");
                if (proxy != null) {
                    addCard("Публичный прокси", "Статус: " + translateState(proxy.optString("status")) + "\nПорт: " + proxy.optInt("listenPort") + "\nHermes API: " + proxy.optString("hermesOrigin"), ACCENT);
                }

                JSONArray files = json.optJSONArray("stateFiles");
                if (files != null) {
                    for (int i = 0; i < files.length(); i++) {
                        JSONObject file = files.optJSONObject(i);
                        addCard("Файл состояния", file.optString("file") + "\nЕсть: " + yesNo(file.optBoolean("exists")) + "\nИзменён: " + file.optString("modifiedAt", "неизвестно"), ACCENT_2);
                    }
                }

                Object processes = json.opt("windowsProcesses");
                addCard("Процессы Windows", summarizeProcesses(processes), WARNING);
            } catch (Exception e) {
                renderRaw("Мониторинг", body);
            }
        });
    }

    private void renderControlActions(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray actions = new JSONObject(body).optJSONArray("actions");
                if (actions == null || actions.length() == 0) {
                    addCard("Действий нет", "Публичный прокси не вернул список разрешённых команд.", WARNING);
                    return;
                }
                for (int i = 0; i < actions.length(); i++) {
                    JSONObject action = actions.optJSONObject(i);
                    addCard(
                            translateAction(action.optString("id", action.optString("title", "action"))),
                            "ID: " + action.optString("id") + "\n" +
                                    translateActionDescription(action.optString("id")) + "\n" +
                                    "Опасное: " + yesNo(action.optBoolean("destructive")),
                            action.optBoolean("destructive") ? WARNING : ACCENT
                    );
                }
            } catch (Exception e) {
                renderRaw("Действия", body);
            }
        });
    }

    private void renderDashboard(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONObject state = json.optJSONObject("state");
                JSONObject gateway = state == null ? null : state.optJSONObject("gateway");
                JSONObject platforms = gateway == null ? null : gateway.optJSONObject("platforms");
                JSONObject sessionsObj = state == null ? null : state.optJSONObject("desktopSessions");
                JSONArray sessions = sessionsObj == null ? null : sessionsObj.optJSONArray("sessions");

                addMetricGrid(new String[][]{
                        {"Gateway", gateway == null ? "неизвестно" : translateState(gateway.optString("gateway_state", "unknown"))},
                        {"Telegram", platformState(platforms, "telegram")},
                        {"API", platformState(platforms, "api_server")},
                        {"Сессии", String.valueOf(sessions == null ? 0 : sessions.length())}
                });

                addCard("Пульт управления", "Переподключай Telegram, перезапускай gateway и Desktop без доступа к компьютеру.", ACCENT_2);
                addCard("Публичный адрес", shortUrl(), ACCENT);
            } catch (Exception e) {
                renderRaw("Состояние", body);
            }
        });
    }

    private void renderHomeSessions(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray sessions = new JSONObject(body).optJSONArray("sessions");
                if (sessions == null || sessions.length() == 0) {
                    addCard("Последние диалоги", "Пока нет сохранённых сессий. Начни с чата или Telegram.", ACCENT);
                    return;
                }
                addSectionTitle("Последние диалоги");
                int limit = Math.min(3, sessions.length());
                for (int i = 0; i < limit; i++) {
                    JSONObject session = sessions.optJSONObject(i);
                    addCompactSessionCard(session);
                }
                if (sessions.length() > limit) {
                    addCard("Все сессии", "Показаны последние " + limit + " из " + sessions.length() + ". Полный список открыт во вкладке «Сессии».", ACCENT);
                }
            } catch (Exception e) {
                addCard("Последние диалоги", "Не удалось прочитать список сессий.", WARNING);
            }
        });
    }

    private void renderSessions(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray sessions = new JSONObject(body).optJSONArray("sessions");
                if (sessions == null || sessions.length() == 0) {
                    addCard("Сессий нет", "Hermes Desktop пока не передал диалоги.", WARNING);
                    return;
                }
                for (int i = 0; i < sessions.length(); i++) {
                    JSONObject session = sessions.optJSONObject(i);
                    addCompactSessionCard(session);
                }
            } catch (Exception e) {
                renderRaw("Сессии", body);
            }
        });
    }

    private void showSessionDetail(JSONObject session) {
        selectTab("Sessions");
        String sessionTitle = session == null ? "Сессия" : session.optString("title", "Сессия");
        String id = session == null ? "" : session.optString("id", "");
        setHeading("Сессия", sessionTitle);
        clearContent();
        addLoadingCard("Сессия", "Загружаю сообщения диалога...");

        if (id.isEmpty()) {
            removeLoadingCards();
            addCard(sessionTitle, "У этой сессии нет id, поэтому историю открыть нельзя.", WARNING);
            return;
        }
        fetchJson("/mobile/sessions/" + encodePathSegment(id), this::renderSessionDetail);
    }

    private void renderSessionDetail(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject session = new JSONObject(body);
                String sessionTitle = session.optString("title", "Сессия");
                String source = session.optString("source", "неизвестно");
                String model = session.optString("model", "неизвестно");
                String id = session.optString("id", "");
                JSONArray messages = session.optJSONArray("messages");
                int messageCount = messages == null ? session.optInt("messageCount", 0) : messages.length();

                setActiveSessionForChat(id, sessionTitle, model, messages);
                setHeading("Сессия", sessionTitle);
                addCard(sessionTitle, "Источник: " + source + "\nСообщений: " + messageCount + "\nМодель: " + model, ACCENT);

                if (messages == null || messages.length() == 0) {
                    addCard("Сообщений нет", "Backend нашёл сессию, но в базе Hermes для неё пока нет сохранённых сообщений.", WARNING);
                } else {
                    addSectionTitle("Сообщения");
                    for (int i = 0; i < messages.length(); i++) {
                        JSONObject message = messages.optJSONObject(i);
                        if (message == null) continue;
                        addSessionMessageBubble(
                                message.optString("role"),
                                message.optString("content"),
                                message.optBoolean("compacted"),
                                message.optInt("rawContentLength", 0)
                        );
                    }
                }

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(8), 0, 0);
                content.addView(row);
                addToolButton(row, "Продолжить в чате", v -> continueSessionInChat(sessionTitle, id));
                addToolButton(row, "К списку", v -> showSessions());
            } catch (Exception e) {
                renderRaw("Сессия", body);
            }
        });
    }

    private void continueSessionInChat(String sessionTitle, String sessionId) {
        showChat();
        if (input != null) input.requestFocus();
    }

    private void renderMcp(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject json = new JSONObject(body);
                JSONArray configured = json.optJSONArray("configuredInCodex");
                if (configured != null) {
                    for (int i = 0; i < configured.length(); i++) {
                        JSONObject server = configured.optJSONObject(i);
                        addCard(
                                server.optString("name", "mcp"),
                                "Команда: " + server.optString("command") + "\n" +
                                        "Аргументы: " + server.optJSONArray("args") + "\n" +
                                        "Источник: " + server.optString("source", "codex"),
                                "stitch".equals(server.optString("name")) ? ACCENT : ACCENT_2
                        );
                    }
                }
                JSONObject stitch = json.optJSONObject("stitch");
                if (stitch != null) {
                    addCard("Stitch", "Настроен в Codex: " + yesNo(stitch.optBoolean("configuredInCodex")) + "\nЛокальное состояние: " + yesNo(stitch.optBoolean("localStateDirExists")), ACCENT);
                }
            } catch (Exception e) {
                renderRaw("MCP", body);
            }
        });
    }

    private void renderCatalogList(String body, String key, String label) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray items = new JSONObject(body).optJSONArray(key);
                if (items == null || items.length() == 0) {
                    addCard(label + "и не найдены", "В каталоге Hermes пока нет данных для этого раздела.", WARNING);
                    return;
                }
                for (int i = 0; i < items.length(); i++) {
                    addCard(label, items.optString(i), ACCENT_2);
                }
            } catch (Exception e) {
                renderRaw(label, body);
            }
        });
    }

    private void renderTools(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject tools = new JSONObject(body).optJSONObject("tools");
                addCard("Наборы инструментов", summarizeTools(tools), ACCENT);
                JSONArray mcp = tools == null ? null : tools.optJSONArray("mcp");
                if (mcp != null && mcp.length() > 0) {
                    for (int i = 0; i < mcp.length(); i++) {
                        JSONObject server = mcp.optJSONObject(i);
                        addCard(server.optString("name", "MCP"), "Команда: " + server.optString("command") + "\nИсточник: " + server.optString("source", "codex"), ACCENT_2);
                    }
                }
            } catch (Exception e) {
                renderRaw("Инструменты", body);
            }
        });
    }

    private void renderMemory(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject settings = new JSONObject(body).optJSONObject("settings");
                addCard("Рабочая среда", summarizeSettings(settings), ACCENT);
                addCard("Режим Windows-first", settings != null && settings.optBoolean("windowsFirst") ? "Включено. Hermes должен работать как Windows-агент и использовать PowerShell/winget для задач Windows." : "Не найдено в SOUL.md.", ACCENT_2);
                addCard("Краткая персона", settings == null ? "Нет данных." : settings.optString("soulPreview", ""), WARNING);
            } catch (Exception e) {
                renderRaw("Память", body);
            }
        });
    }

    private void renderGateway(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONObject gateway = new JSONObject(body);
                JSONObject platforms = gateway.optJSONObject("platforms");
                addMetricGrid(new String[][]{
                        {"Статус", translateState(gateway.optString("gateway_state", "unknown"))},
                        {"Агенты", String.valueOf(gateway.optInt("active_agents", 0))},
                        {"Telegram", platformState(platforms, "telegram")},
                        {"API", platformState(platforms, "api_server")}
                });
                addCard("Процесс", "PID: " + gateway.optInt("pid", 0) + "\nОбновлено: " + gateway.optString("updated_at", ""), ACCENT_2);
            } catch (Exception e) {
                renderRaw("Gateway", body);
            }
        });
    }

    private void renderModels(String body) {
        main.post(() -> {
            removeLoadingCards();
            try {
                JSONArray models = new JSONObject(body).optJSONArray("data");
                if (models == null || models.length() == 0) {
                    addCard("Моделей нет", "Hermes API вернул пустой список моделей.", WARNING);
                    return;
                }
                for (int i = 0; i < models.length(); i++) {
                    JSONObject model = models.optJSONObject(i);
                    addCard(model.optString("id", "model"), "Провайдер: " + model.optString("owned_by") + "\nRoot: " + model.optString("root"), ACCENT_2);
                }
            } catch (Exception e) {
                renderRaw("Модели", body);
            }
        });
    }

    private void renderRaw(String title, String body) {
        main.post(() -> {
            removeLoadingCards();
            TextView raw = label(title + "\n" + pretty(body), 13, TEXT, Typeface.NORMAL);
            raw.setPadding(dp(12), dp(12), dp(12), dp(12));
            raw.setBackground(round(SURFACE, dp(18), LINE, 1));
            content.addView(raw);
        });
    }

    private void addMetricGrid(String[][] metrics) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        grid.setDividerDrawable(verticalSpace(10));
        content.addView(grid);

        for (int i = 0; i < metrics.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            grid.addView(row);
            addMetric(row, metrics[i][0], metrics[i][1]);
            if (i + 1 < metrics.length) {
                addMetric(row, metrics[i + 1][0], metrics[i + 1][1]);
            }
        }
    }

    private void addMetric(LinearLayout row, String title, String value) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(SURFACE, dp(22), LINE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(10), dp(10));
        row.addView(card, lp);

        card.addView(label(title, 11, MUTED, Typeface.BOLD));
        TextView valueView = label(value, 19, TEXT, Typeface.BOLD);
        valueView.setPadding(0, dp(4), 0, 0);
        card.addView(valueView);
    }

    private LinearLayout addCard(String title, String text, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(round(SURFACE, dp(22), LINE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(8));
        content.addView(card, lp);

        View stripe = new View(this);
        stripe.setBackground(round(accent, dp(6), 0, 0));
        LinearLayout.LayoutParams stripeLp = new LinearLayout.LayoutParams(dp(5), LinearLayout.LayoutParams.MATCH_PARENT);
        stripeLp.setMargins(0, 0, dp(12), 0);
        card.addView(stripe, stripeLp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(label(title, 16, TEXT, Typeface.BOLD));
        TextView copy = label(text, 13, MUTED, Typeface.NORMAL);
        copy.setPadding(0, dp(5), 0, 0);
        body.addView(copy);
        return card;
    }

    private void addCompactSessionCard(JSONObject session) {
        if (session == null) return;
        String title = session.optString("title", "Диалог");
        int messages = session.optInt("messageCount", 0);
        String model = session.optString("model", "");
        String detail = messages + " сообщ." + (model.isEmpty() || "неизвестно".equals(model) ? "" : " · " + model);
        LinearLayout card = addCard(title, detail + "\nНажми, чтобы открыть.", ACCENT_2);
        card.setOnClickListener(v -> showSessionDetail(session));
    }

    private void addSectionTitle(String text) {
        TextView view = label(text, 18, TEXT, Typeface.BOLD);
        view.setPadding(0, dp(18), 0, dp(2));
        content.addView(view);
    }

    private void addLoadingCard(String title, String text) {
        TextView card = label(title + "\n" + text, 14, MUTED, Typeface.NORMAL);
        card.setTag("loading");
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(SURFACE, dp(20), LINE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, dp(10));
        content.addView(card, lp);
    }

    private void removeLoadingCards() {
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            View child = content.getChildAt(i);
            if ("loading".equals(child.getTag())) {
                content.removeViewAt(i);
            }
        }
    }

    private void fetchJson(String path, BodyHandler handler) {
        if (!hasConnectionProfile()) {
            setStatus("не настроено", WARNING);
            main.post(() -> {
                removeLoadingCards();
                addConnectionForm("Подключение не настроено", "Сначала укажи публичный URL Hermes и токен доступа. После этого разделы приложения начнут загружаться с выбранного сервера.", true);
            });
            return;
        }
        setStatus("загрузка", MUTED);
        int requestVersion = screenVersion;
        io.execute(() -> {
            try {
                String body = request("GET", endpoint(path), null);
                if (requestVersion != screenVersion) return;
                handler.handle(body);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                if (requestVersion != screenVersion) return;
                main.post(() -> {
                    removeLoadingCards();
                    addCard("Запрос не выполнен", e.getMessage(), ERROR);
                });
                setStatus("ошибка", ERROR);
            }
        });
    }

    private void checkHealth() {
        if (!hasConnectionProfile()) {
            setStatus("не настроено", WARNING);
            return;
        }
        setStatus("проверка", MUTED);
        io.execute(() -> {
            try {
                request("GET", endpoint("/mobile/status"), null);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                setStatus("офлайн", ERROR);
            }
        });
    }

    private void sendMessage() {
        if (input == null) return;
        if (!hasConnectionProfile()) {
            addSystem("Сначала настрой подключение к Hermes в настройках.");
            showSettings();
            return;
        }
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;

        input.setText("");
        chatDraft = "";
        try {
            history.add(message("user", text));
            saveChatState();
        } catch (Exception ignored) {
        }
        addBubble("Вы", text, true);
        sendButton.setEnabled(false);
        setStatus("думаю", WARNING);
        String taskId = addTask("Чат Hermes", "chat", shortenNotification(text, 180));

        io.execute(() -> {
            try {
                addTaskEvent(taskId, "Отправляю сообщение");
                JSONObject payload = new JSONObject();
                payload.put("model", currentModel);
                payload.put("messages", new JSONArray(history));
                payload.put("stream", false);

                addTaskEvent(taskId, "Ожидаю ответ " + currentModel);
                String response = request("POST", endpoint("/v1/chat/completions"), payload.toString());
                JSONObject json = new JSONObject(response);
                String answer = json.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .optString("content", response);
                history.add(message("assistant", answer));
                saveChatState();
                finishTask(taskId, true, answer);
                main.post(() -> addBubble("Hermes", answer, false));
                showHermesNotification("Hermes ответил", answer, false);
                setStatus("онлайн", ACCENT);
            } catch (Exception e) {
                finishTask(taskId, false, e.getMessage());
                main.post(() -> addSystem("Ошибка: " + e.getMessage()));
                showHermesNotification("Ошибка Hermes", e.getMessage(), true);
                setStatus("ошибка", ERROR);
            } finally {
                main.post(() -> sendButton.setEnabled(true));
            }
        });
    }

    private void startVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажи задачу для Hermes");
        try {
            startActivityForResult(intent, REQUEST_VOICE_INPUT);
        } catch (ActivityNotFoundException e) {
            addSystem("Голосовой ввод недоступен на этом телефоне.");
        }
    }

    private JSONObject message(String role, String content) throws Exception {
        JSONObject item = new JSONObject();
        item.put("role", role);
        item.put("content", content);
        return item;
    }

    private void loadSettings() {
        SharedPreferences prefs = getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE);
        currentBaseUrl = prefs.getString(HermesPollReceiver.KEY_BASE_URL, BuildConfig.DEFAULT_HERMES_URL);
        currentToken = prefs.getString(HermesPollReceiver.KEY_TOKEN, BuildConfig.DEFAULT_HERMES_TOKEN);
        currentModel = prefs.getString("model", currentModel);
        currentBaseUrl = normalizedPublicUrl(currentBaseUrl);
        loadChatState(prefs);
        if (!currentBaseUrl.equals(prefs.getString(HermesPollReceiver.KEY_BASE_URL, ""))) {
            saveSettings();
        }
    }

    private void saveSettings() {
        getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE)
                .edit()
                .putString(HermesPollReceiver.KEY_BASE_URL, currentBaseUrl)
                .putString(HermesPollReceiver.KEY_TOKEN, currentToken)
                .putString("model", currentModel)
                .apply();
    }

    private void loadChatState(SharedPreferences prefs) {
        currentChatSessionId = prefs.getString("chat_session_id", "");
        currentChatSessionTitle = prefs.getString("chat_session_title", "");
        chatDraft = prefs.getString("chat_draft", "");
        history.clear();
        try {
            JSONArray saved = new JSONArray(prefs.getString("chat_history", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject item = saved.optJSONObject(i);
                if (item == null) continue;
                String role = item.optString("role", "");
                String content = item.optString("content", "");
                if (isChatRole(role) && !content.isEmpty()) history.add(message(role, content));
            }
        } catch (Exception ignored) {
        }
    }

    private void saveChatState() {
        JSONArray saved = new JSONArray();
        for (JSONObject item : history) saved.put(item);
        getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE)
                .edit()
                .putString("chat_session_id", currentChatSessionId)
                .putString("chat_session_title", currentChatSessionTitle)
                .putString("chat_draft", chatDraft)
                .putString("chat_history", saved.toString())
                .apply();
    }

    private void saveVisibleChatDraft() {
        if (input != null) {
            chatDraft = input.getText().toString();
            saveChatState();
        }
    }

    private void setActiveSessionForChat(String id, String title, String model, JSONArray sessionMessages) {
        currentChatSessionId = id == null ? "" : id;
        currentChatSessionTitle = title == null ? "" : title;
        if (model != null && !model.isEmpty() && !"неизвестно".equals(model)) currentModel = model;
        history.clear();
        if (sessionMessages != null) {
            for (int i = 0; i < sessionMessages.length(); i++) {
                JSONObject item = sessionMessages.optJSONObject(i);
                if (item == null) continue;
                String role = item.optString("role", "");
                String content = item.optString("content", "");
                if (!isChatRole(role) || content.isEmpty()) continue;
                try {
                    history.add(message(role, content));
                } catch (Exception ignored) {
                }
            }
        }
        chatDraft = "";
        saveChatState();
        saveSettings();
    }

    private boolean isChatRole(String role) {
        return "user".equals(role) || "assistant".equals(role) || "system".equals(role);
    }

    private void scheduleSessionPolling() {
        HermesPollReceiver.schedule(this);
    }

    private String addTask(String title, String kind, String detail) {
        String id = "task-" + System.currentTimeMillis();
        try {
            JSONObject task = new JSONObject();
            task.put("id", id);
            task.put("title", title);
            task.put("kind", kind);
            task.put("detail", detail);
            task.put("status", "running");
            task.put("startedAt", System.currentTimeMillis());
            JSONArray events = new JSONArray();
            events.put("Запущено");
            task.put("events", events);
            taskLog.add(0, task);
            trimTaskLog();
            saveTaskLog();
        } catch (Exception ignored) {
        }
        return id;
    }

    private void addTaskEvent(String taskId, String event) {
        JSONObject task = findTask(taskId);
        if (task == null) return;
        JSONArray events = task.optJSONArray("events");
        if (events == null) {
            events = new JSONArray();
            try {
                task.put("events", events);
            } catch (Exception ignored) {
            }
        }
        events.put(event);
        saveTaskLog();
    }

    private void finishTask(String taskId, boolean success, String detail) {
        JSONObject task = findTask(taskId);
        if (task == null) return;
        try {
            task.put("status", success ? "done" : "failed");
            task.put("finishedAt", System.currentTimeMillis());
            if (detail != null && !detail.isEmpty()) task.put("detail", shortenNotification(detail, 700));
            addTaskEvent(taskId, success ? "Завершено" : "Ошибка");
            saveTaskLog();
        } catch (Exception ignored) {
        }
    }

    private JSONObject findTask(String taskId) {
        for (JSONObject task : taskLog) {
            if (taskId.equals(task.optString("id"))) return task;
        }
        return null;
    }

    private void loadTaskLog() {
        taskLog.clear();
        String raw = getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE).getString("task_log", "[]");
        try {
            JSONArray saved = new JSONArray(raw);
            for (int i = 0; i < saved.length(); i++) {
                JSONObject task = saved.optJSONObject(i);
                if (task != null) taskLog.add(task);
            }
            trimTaskLog();
        } catch (Exception ignored) {
        }
    }

    private void saveTaskLog() {
        JSONArray array = new JSONArray();
        for (JSONObject task : taskLog) array.put(task);
        getSharedPreferences(HermesPollReceiver.PREFS, MODE_PRIVATE)
                .edit()
                .putString("task_log", array.toString())
                .apply();
    }

    private void trimTaskLog() {
        while (taskLog.size() > 30) taskLog.remove(taskLog.size() - 1);
    }

    private void clearCompletedTasks() {
        for (int i = taskLog.size() - 1; i >= 0; i--) {
            String status = taskLog.get(i).optString("status");
            if ("done".equals(status) || "failed".equals(status)) taskLog.remove(i);
        }
        saveTaskLog();
    }

    private String translateTaskStatus(String status) {
        if ("running".equals(status)) return "выполняется";
        if ("done".equals(status)) return "готово";
        if ("failed".equals(status)) return "ошибка";
        return status;
    }

    private void createNotificationChannels() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        NotificationChannel events = new NotificationChannel(
                NOTIFICATION_CHANNEL_EVENTS,
                "Hermes: ответы и команды",
                NotificationManager.IMPORTANCE_HIGH
        );
        events.setDescription("Ответы Hermes, результаты Windows-задач и ошибки управления.");
        events.enableVibration(true);
        events.setShowBadge(true);
        manager.createNotificationChannel(events);
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_POST_NOTIFICATIONS);
        }
    }

    private boolean notificationsAllowed() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void showHermesNotification(String notificationTitle, String notificationText, boolean error) {
        if (!notificationsAllowed()) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String cleanText = shortenNotification(notificationText, 900);
        Notification notification = new Notification.Builder(this, NOTIFICATION_CHANNEL_EVENTS)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(notificationTitle)
                .setContentText(shortenNotification(cleanText, 90))
                .setStyle(new Notification.BigTextStyle().bigText(cleanText))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setColor(error ? ERROR : ACCENT)
                .setCategory(error ? Notification.CATEGORY_ERROR : Notification.CATEGORY_MESSAGE)
                .setPriority(error ? Notification.PRIORITY_HIGH : Notification.PRIORITY_DEFAULT)
                .build();

        manager.notify(nextNotificationId(), notification);
    }

    private synchronized int nextNotificationId() {
        notificationSeq++;
        if (notificationSeq > 9999) notificationSeq = 1000;
        return notificationSeq;
    }

    private String shortenNotification(String text, int max) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (value.length() <= max) return value;
        return value.substring(0, Math.max(0, max - 1)).trim() + "…";
    }

    private String windowsTaskPrompt(String task) {
        return "Выполни задачу на Windows-компьютере пользователя. "
                + "Для работы с Windows, приложениями, окнами, Outlook, TrueConf, файлами, PowerShell, winget, службами и GUI используй доступные Windows MCP/desktop-touch/PowerShell инструменты, а не Linux apt. "
                + "Если для действия нужен клик или авторизация пользователя, выведи окно или чётко попроси пользователя подтвердить. "
                + "Не ограничивайся советами, сначала попробуй выполнить задачу. "
                + "Ответь кратко по результату.\n\nЗадача: " + task;
    }

    private String request(String method, String urlText, String body) throws Exception {
        try {
            return requestOnce(method, urlText, body);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception firstError) {
            String fallbackUrl = fallbackEndpoint(urlText);
            if (fallbackUrl == null || fallbackUrl.equals(urlText)) {
                throw firstError;
            }
            try {
                String response = requestOnce(method, fallbackUrl, body);
                currentBaseUrl = endpointRoot(fallbackUrl);
                saveSettings();
                return response;
            } catch (Exception secondError) {
                firstError.addSuppressed(secondError);
                throw firstError;
            }
        }
    }

    private String requestOnce(String method, String urlText, String body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlText).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(180_000);
        connection.setRequestProperty("Accept", "application/json");
        if (!currentToken.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + currentToken);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(connection.getOutputStream(), StandardCharsets.UTF_8))) {
                writer.write(body);
            }
        }

        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        String text = readAll(stream);
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + ": " + text);
        }
        return text;
    }

    private String fallbackEndpoint(String urlText) {
        try {
            URL url = new URL(urlText);
            String path = url.getFile();
            String currentRoot = endpointRoot(urlText);
            String fallbackRoot = isLanUrl(currentRoot)
                    ? normalizedPublicUrl(BuildConfig.DEFAULT_HERMES_URL)
                    : LAN_FALLBACK_URL;
            if (fallbackRoot.isEmpty() || fallbackRoot.equals(currentRoot)) {
                return null;
            }
            return fallbackRoot + path;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String endpointRoot(String urlText) {
        try {
            URL url = new URL(urlText);
            int port = url.getPort();
            String root = url.getProtocol() + "://" + url.getHost() + (port >= 0 ? ":" + port : "");
            return normalizedPublicUrl(root);
        } catch (Exception ignored) {
            return "";
        }
    }

    private boolean isLanUrl(String value) {
        String lower = value == null ? "" : value.trim().toLowerCase(Locale.US);
        return lower.contains("192.168.137.1")
                || lower.startsWith("http://192.168.")
                || lower.startsWith("https://192.168.")
                || lower.startsWith("http://10.")
                || lower.startsWith("https://10.")
                || lower.startsWith("http://172.16.")
                || lower.startsWith("https://172.16.");
    }

    private String readAll(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private String endpoint(String path) {
        String rootUrl = normalizedPublicUrl(currentBaseUrl);
        if (rootUrl.isEmpty()) {
            throw new IllegalStateException("Сначала укажи публичный URL Hermes в настройках.");
        }
        while (rootUrl.endsWith("/")) rootUrl = rootUrl.substring(0, rootUrl.length() - 1);
        return rootUrl + path;
    }

    private String normalizedPublicUrl(String value) {
        String rootUrl = value == null ? "" : value.trim();
        if (rootUrl.isEmpty()) {
            return "";
        }
        if (!rootUrl.startsWith("http://") && !rootUrl.startsWith("https://")) {
            rootUrl = "https://" + rootUrl;
        }
        while (rootUrl.endsWith("/")) rootUrl = rootUrl.substring(0, rootUrl.length() - 1);
        return rootUrl.trim();
    }

    private boolean hasConnectionProfile() {
        return !normalizedPublicUrl(currentBaseUrl).isEmpty();
    }

    private boolean isLocalOnlyUrl(String value) {
        String lower = value == null ? "" : value.trim().toLowerCase(Locale.US);
        return lower.startsWith("http://127.")
                || lower.startsWith("https://127.")
                || lower.startsWith("http://localhost")
                || lower.startsWith("https://localhost")
                || lower.startsWith("http://10.0.2.2")
                || lower.startsWith("https://10.0.2.2");
    }

    private String encodePathSegment(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) {
            return value;
        }
    }

    private void addSessionMessageBubble(String role, String text, boolean compacted, int rawContentLength) {
        boolean mine = "user".equals(role);
        boolean tool = "tool".equals(role);
        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(13), dp(10), dp(13), dp(10));
        bubble.setBackground(round(mine ? USER_BUBBLE : SURFACE, dp(22), mine ? USER_BUBBLE_LINE : tool ? ACCENT_2 : LINE, 1));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(mine ? dp(34) : tool ? dp(18) : 0, dp(8), mine ? 0 : tool ? dp(18) : dp(34), 0);
        content.addView(bubble, lp);

        String heading = roleTitle(role);
        if (tool && compacted && rawContentLength > 0) {
            heading += " · сжато из " + rawContentLength + " симв.";
        }
        bubble.addView(label(heading, 11, mine ? ACCENT : ACCENT_2, Typeface.BOLD));
        TextView body = label(text == null || text.isEmpty() ? "..." : text, 15, TEXT, Typeface.NORMAL);
        body.setPadding(0, dp(4), 0, 0);
        bubble.addView(body);
    }

    private void addBubble(String who, String text, boolean mine) {
        if (messages == null) return;
        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(mine ? dp(14) : dp(2), mine ? dp(10) : dp(6), mine ? dp(14) : dp(2), mine ? dp(10) : dp(6));
        if (mine) {
            bubble.setBackground(round(USER_BUBBLE, dp(22), USER_BUBBLE_LINE, 1));
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(mine ? dp(72) : 0, 0, mine ? 0 : dp(8), 0);
        messages.addView(bubble, lp);

        if (!mine) {
            bubble.addView(label(who, 12, ACCENT_2, Typeface.BOLD));
        }
        TextView body = label(chatDisplayText(text, mine), 16, TEXT, Typeface.NORMAL);
        body.setPadding(0, mine ? 0 : dp(5), 0, 0);
        bubble.addView(body);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void addSystem(String text) {
        if (messages == null) return;
        TextView line = label(text, 13, MUTED, Typeface.BOLD);
        line.setGravity(Gravity.CENTER);
        line.setPadding(dp(12), dp(9), dp(12), dp(9));
        line.setBackground(round(FIELD_BG, dp(18), LINE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(2), 0, dp(2));
        messages.addView(line, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private String chatDisplayText(String text, boolean mine) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) return "...";
        if (!mine && value.length() > 1200 && (value.startsWith("{") || value.startsWith("["))) {
            return "Служебные данные сжаты. Первые символы:\n" + shortenNotification(value, 700);
        }
        return value;
    }

    private EditText field(String hint, String value, boolean multiLine) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setText(value);
        edit.setTextColor(TEXT);
        edit.setHintTextColor(DIM);
        edit.setTextSize(15);
        edit.setSingleLine(!multiLine);
        edit.setInputType(multiLine
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        edit.setPadding(dp(14), dp(11), dp(14), dp(11));
        edit.setBackground(round(FIELD_BG, dp(18), LINE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        edit.setLayoutParams(lp);
        return edit;
    }

    private Button accentButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(gradient(ACCENT, ACCENT_END, dp(18)));
        return button;
    }

    private Button ghostButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(TEXT);
        button.setTextSize(12);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setBackground(round(SURFACE, dp(18), LINE, 1));
        return button;
    }

    private TextView label(String text, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, style);
        return view;
    }

    private GradientDrawable round(int color, int radius, int strokeColor, int strokeWidth) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) drawable.setStroke(dp(strokeWidth), strokeColor);
        return drawable;
    }

    private GradientDrawable gradient(int top, int bottom, int radius) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable transparent() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.TRANSPARENT);
        return drawable;
    }

    private GradientDrawable verticalSpace(int heightDp) {
        GradientDrawable drawable = transparent();
        drawable.setSize(1, dp(heightDp));
        return drawable;
    }

    private String platformState(JSONObject platforms, String name) {
        if (platforms == null) return "неизвестно";
        JSONObject item = platforms.optJSONObject(name);
        return item == null ? "неизвестно" : translateState(item.optString("state", "unknown"));
    }

    private String platformValue(JSONObject platforms, String name) {
        if (platforms == null) return "неизвестно";
        Object value = platforms.opt(name);
        if (value == null || JSONObject.NULL.equals(value)) return "не настроено";
        if (value instanceof JSONArray && ((JSONArray) value).length() == 0) return "не настроено";
        if (value instanceof JSONObject && ((JSONObject) value).length() == 0) return "не настроено";
        String text = String.valueOf(value);
        return text.trim().isEmpty() || "[]".equals(text.trim()) || "{}".equals(text.trim()) ? "не настроено" : text;
    }

    private String summarizeChannels(JSONObject platforms) {
        if (platforms == null) return "Каталог каналов не передан.";
        JSONArray names = platforms.names();
        if (names == null || names.length() == 0) return "Платформы не найдены.";
        int configured = 0;
        StringBuilder active = new StringBuilder();
        for (int i = 0; i < names.length(); i++) {
            String name = names.optString(i);
            String value = platformValue(platforms, name);
            if (!"не настроено".equals(value)) {
                configured++;
                if (active.length() > 0) active.append(", ");
                active.append(name);
            }
        }
        return "Настроено: " + configured + " из " + names.length() + "\n" + (active.length() == 0 ? "Активных платформ нет." : active.toString());
    }

    private String joinArray(JSONArray array) {
        if (array == null || array.length() == 0) return "Нет данных.";
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < array.length(); i++) {
            if (i > 0) builder.append(", ");
            builder.append(array.optString(i));
        }
        return builder.toString();
    }

    private String summarizeProcesses(Object processes) {
        if (processes == null || JSONObject.NULL.equals(processes)) return "Нет данных о процессах.";
        if (processes instanceof JSONArray) {
            JSONArray array = (JSONArray) processes;
            int hermes = 0;
            int cloudflared = 0;
            int node = 0;
            int wsl = 0;
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                String name = item == null ? "" : item.optString("Name", item.optString("name", ""));
                if (name.contains("hermes-agent")) hermes++;
                if (name.contains("cloudflared")) cloudflared++;
                if ("node.exe".equalsIgnoreCase(name) || "node".equalsIgnoreCase(name)) node++;
                if (name.toLowerCase().contains("wsl")) wsl++;
            }
            return "Hermes Desktop: " + hermes + "\ncloudflared: " + cloudflared + "\nnode: " + node + "\nWSL: " + wsl;
        }
        return String.valueOf(processes);
    }

    private String summarizeStateFiles(JSONArray files) {
        if (files == null || files.length() == 0) return "Нет данных.";
        int existing = 0;
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null) continue;
            if (file.optBoolean("exists")) existing++;
            String path = file.optString("file", "");
            int slash = Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/'));
            String name = slash >= 0 ? path.substring(slash + 1) : path;
            if (names.length() > 0) names.append(", ");
            names.append(name.isEmpty() ? "файл" : name);
        }
        return "Доступно: " + existing + " из " + files.length() + "\n" + names;
    }

    private String summarizeTools(JSONObject tools) {
        if (tools == null) return "Инструменты не переданы.";
        JSONArray toolsets = tools.optJSONArray("toolsets");
        JSONArray mcp = tools.optJSONArray("mcp");
        return "Наборы: " + joinArray(toolsets) + "\nMCP серверов: " + (mcp == null ? 0 : mcp.length());
    }

    private String summarizeSettings(JSONObject settings) {
        if (settings == null) return "Настройки не переданы.";
        return "Провайдер: " + settings.optString("modelProvider", "неизвестно") + "\n" +
                "Модель: " + settings.optString("defaultModel", "неизвестно") + "\n" +
                "Рабочая папка: " + settings.optString("workspace", "неизвестно");
    }

    private String summarizeKanbanRitual(String text) {
        try {
            JSONObject json = new JSONObject(text);
            if (json.has("summary")) return json.optString("summary");
            if (json.has("report")) return json.optString("report");
            if (json.has("markdown")) return json.optString("markdown");
            if (json.has("result")) return String.valueOf(json.opt("result"));
            return pretty(text);
        } catch (Exception ignored) {
            return text;
        }
    }

    private String translateState(String state) {
        if (state == null) return "неизвестно";
        switch (state) {
            case "ok":
                return "ок";
            case "running":
                return "запущен";
            case "connected":
                return "подключён";
            case "stopped":
                return "остановлен";
            case "offline":
                return "офлайн";
            case "error":
                return "ошибка";
            case "unknown":
                return "неизвестно";
            default:
                return state;
        }
    }

    private String yesNo(boolean value) {
        return value ? "да" : "нет";
    }

    private String pretty(String text) {
        try {
            if (text.trim().startsWith("[")) return new JSONArray(text).toString(2);
            return new JSONObject(text).toString(2);
        } catch (Exception ignored) {
            return text;
        }
    }

    private String summarizeControlResult(String text) {
        try {
            JSONObject json = new JSONObject(text);
            String action = json.optString("action", "control");
            String statusText = translateState(json.optString("status", "ok"));
            String note = json.optString("note", "");
            if (!note.isEmpty()) {
                return translateAction(action) + ": " + statusText + "\n" + note;
            }
            return translateAction(action) + ": " + statusText;
        } catch (Exception ignored) {
            return text;
        }
    }

    private String translateAction(String action) {
        if ("refresh_status".equals(action)) return "Обновление";
        if ("restart_gateway".equals(action)) return "Перезапуск gateway";
        if ("reconnect_telegram".equals(action)) return "Telegram";
        if ("open_desktop".equals(action)) return "Открытие Desktop";
        if ("restart_desktop".equals(action)) return "Перезапуск Desktop";
        return action;
    }

    private String translateActionDescription(String action) {
        if ("refresh_status".equals(action)) return "Перезагрузить данные о Hermes, Gateway, Telegram и сессиях.";
        if ("restart_gateway".equals(action)) return "Перезапустить Hermes Gateway в WSL и переподключить интеграции.";
        if ("reconnect_telegram".equals(action)) return "Обновить соединение Telegram через безопасный restart gateway.";
        if ("open_desktop".equals(action)) return "Открыть Hermes Desktop на Windows, если окно закрыто.";
        if ("restart_desktop".equals(action)) return "Принудительно перезапустить окно Hermes Desktop.";
        return "Команда публичного прокси.";
    }

    private String shortUrl() {
        if (currentBaseUrl == null || currentBaseUrl.trim().isEmpty()) return "local";
        return currentBaseUrl.replace("https://", "").replace("http://", "");
    }

    private String roleTitle(String role) {
        return "assistant".equals(role) ? "Hermes" : "user".equals(role) ? "Вы" : "tool".equals(role) ? "Инструмент" : role;
    }

    private void setHeading(String newTitle, String newSubtitle) {
        title.setText(newTitle);
        subtitle.setText(newSubtitle);
    }

    private void clearContent() {
        saveVisibleChatDraft();
        screenVersion++;
        content.removeAllViews();
        if (fixedFooter != null) {
            fixedFooter.removeAllViews();
            fixedFooter.setVisibility(View.GONE);
        }
        if (mainScroll != null) mainScroll.post(() -> mainScroll.scrollTo(0, 0));
        messages = null;
        chatScroll = null;
        input = null;
        sendButton = null;
        baseUrlField = null;
        tokenField = null;
        modelField = null;
    }

    private void setStatus(String text, int color) {
        main.post(() -> {
            status.setText(text);
            status.setTextColor(color);
            int bg = color == ERROR ? STATUS_ERROR_BG : color == WARNING ? STATUS_WARN_BG : STATUS_OK_BG;
            status.setBackground(round(bg, dp(18), LINE, 1));
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private interface BodyHandler {
        void handle(String body);
    }
}
