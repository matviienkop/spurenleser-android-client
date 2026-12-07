package pl.pasha.spurenleser;

import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import androidx.appcompat.app.AlertDialog;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class DashboardActivity extends SecureActivity {
    private final BackendClient api = new BackendClient();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final List<JSONObject> devices = new ArrayList<>();
    private final Map<String, JSONObject> positions = new HashMap<>();
    private final Map<String, JSONObject> batteries = new HashMap<>();
    private LinearLayout root;
    private TextView status, detail, routeTime;
    private LinearLayout routeTools;
    private SeekBar routeSeek;
    private Button select;
    private View routeButton;
    private FrameLayout mapFrame;
    private LinearLayout topOverlay, bottomOverlay;
    private ImageButton mapMenu;
    private GoogleTrackerMap googleMap;
    private CoordinatorLayout mapCanvas;
    private ScrollView devicesPage;
    private LinearLayout deviceList;
    private NestedScrollView sheet;
    private FrameLayout trackerOverlay;
    private com.google.android.material.navigation.NavigationBarView navigation;
    private boolean landscape;
    private TextView screenTitle, telemetry, powerStatus, motionStatus;
    private LinearLayout historyActions, liveState, deviceActions, compactHeader, compactState;
    private TextView compactPower, compactMotion, compactAge;
    private Button historyDay;
    private Button emptyAdd;
    private int currentPage = R.id.nav_map, restoredPage = R.id.nav_map;
    private String restoredDevice = "";
    private boolean restoreRoute, restoreTracker;
    private boolean started;
    private WebView map;
    private AccountPanel account, profilePanel;
    private String token = "", selected = "";
    private volatile boolean closed;
    private boolean loading, mapReady, resumed;
    private String routeSummary = "", syncSummary = "Загрузка трекеров…";
    private int generation;
    private Instant from = Instant.now().minus(Duration.ofDays(1)), to = Instant.now();
    private JSONArray route = new JSONArray();
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (resumed && !token.isEmpty()) { if (!loading) loadDevices(false); timer.postDelayed(this, 30000); }
        }
    };
    static boolean hasSession(Context context) {
        try {
            String value = new KeyStore(context, "spurenleser-account-v1", "account_session").load(BackendClient.BASE_URL);
            return value != null && Instant.parse(new JSONObject(value).getString("expires_at")).isAfter(Instant.now());
        } catch (Exception error) { return false; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(state!=null) {
            restoredPage=state.getInt("destination",R.id.nav_map); restoredDevice=state.getString("selected_device","");
            from=Instant.ofEpochMilli(state.getLong("history_from",from.toEpochMilli())); to=Instant.ofEpochMilli(state.getLong("history_to",to.toEpochMilli()));
            restoreRoute=state.getBoolean("restore_route",false); restoreTracker=state.getBoolean("tracker_open",false);
        }
        if(!getSharedPreferences("service",MODE_PRIVATE).contains("url")) {
            root();label(root,"Сервер Spurenleser",28);label(root,"Сначала укажите сервер, на котором находится ваш аккаунт.",16);button(root,"Указать адрес сервера",this::serverSettings);serverSettings();
        }else login();
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private void root() {
        root = column(); root.setBackgroundColor(tone(com.google.android.material.R.attr.colorSurface)); setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()); return insets;
        });
    }
    private TextView label(LinearLayout parent, String value, int size) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(tone(com.google.android.material.R.attr.colorOnSurface));
        view.setPadding(dp(16),dp(6),dp(16),dp(6)); parent.addView(view); return view;
    }
    private Button button(LinearLayout parent, String value, Runnable action) {
        Button view = new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle); view.setText(value); view.setAllCaps(false); view.setMinHeight(dp(48));
        view.setOnClickListener(v -> action.run()); LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2); params.setMargins(dp(16),dp(4),dp(16),dp(4)); parent.addView(view,params); return view;
    }
    private MaterialButton action(LinearLayout parent,String text,int icon,Runnable run) {
        MaterialButton view=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setStrokeWidth(0); view.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        view.setMinWidth(0); view.setMinimumWidth(0); view.setPadding(dp(16),0,dp(16),0); view.setInsetTop(0); view.setInsetBottom(0);
        view.setIconResource(icon); view.setIconSize(dp(24)); view.setIconPadding(dp(12)); view.setIconGravity(MaterialButton.ICON_GRAVITY_START);
        view.setText(text); view.setAllCaps(false); view.setTextSize(14); view.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        view.setTextColor(tone(com.google.android.material.R.attr.colorOnSurface));
        view.setIconTint(android.content.res.ColorStateList.valueOf(tone(com.google.android.material.R.attr.colorOnSurfaceVariant)));
        view.setContentDescription(text); view.setTooltipText(text);
        parent.addView(view,new LinearLayout.LayoutParams(-1,dp(48)));
        view.setOnClickListener(v -> run.run());return view;
    }
    private ImageButton icon(LinearLayout parent,int drawable,Runnable action) {
        ImageButton view = new ImageButton(this); view.setImageResource(drawable); view.setImageTintList(android.content.res.ColorStateList.valueOf(tone(com.google.android.material.R.attr.colorOnSurfaceVariant))); view.setBackgroundResource(android.R.drawable.list_selector_background); view.setOnClickListener(v -> action.run()); parent.addView(view); return view;
    }
    private void login() {
        dismissProtectedDialogs(); closeTracker();
        generation++; loading = false; token = ""; selected = ""; clearRoute(); devices.clear(); positions.clear(); batteries.clear();
        timer.removeCallbacks(refresh);
        if (account != null) { account.close(); account = null; }
        closeMap();
        root(); ScrollView scroll = new ScrollView(this); root.addView(scroll);
        LinearLayout form = column(); form.setPadding(dp(24),dp(32),dp(24),dp(24)); scroll.addView(form);
        label(form, "Spurenleser", 16);
        button(form,"Сервер: "+BackendClient.BASE_URL,this::serverSettings);
        account = new AccountPanel(this, form, false, value -> { token = value; dashboard(); }, this::login);
    }
    private int tone(int attribute) { return MaterialColors.getColor(this,attribute,"Spurenleser"); }
    private void dashboard() {
        if (account != null) { account.close(); account = null; }
        root();
        landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout dashboardBody=root;
        if(landscape) {
            root.setOrientation(LinearLayout.HORIZONTAL); dashboardBody=column(); root.addView(dashboardBody,new LinearLayout.LayoutParams(0,-1,1));
        }
        topOverlay = column(); dashboardBody.addView(topOverlay);
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); topOverlay.addView(bar);
        ImageButton profile = icon(bar,R.drawable.ic_menu,this::accountMenu); describe(profile,"Меню приложения");
        screenTitle = label(bar,"Устройства",20); screenTitle.setTypeface(null,android.graphics.Typeface.BOLD);
        screenTitle.setLayoutParams(new LinearLayout.LayoutParams(0,dp(56),1)); screenTitle.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton add=icon(bar,R.drawable.ic_add,this::claim); describe(add,"Добавить трекер");
        status = label(topOverlay,"Загрузка трекеров…",12); status.setTextColor(tone(com.google.android.material.R.attr.colorOnSurfaceVariant));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout content = new FrameLayout(this); dashboardBody.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        mapCanvas = new CoordinatorLayout(this); content.addView(mapCanvas,new FrameLayout.LayoutParams(-1,-1));
        mapFrame = new FrameLayout(this);
        CoordinatorLayout.LayoutParams mapParams=new CoordinatorLayout.LayoutParams(-1,-1);
        mapCanvas.addView(mapFrame,mapParams);
        sheet = new NestedScrollView(this); sheet.setFillViewport(false); sheet.setClipToPadding(false); round(sheet);
        bottomOverlay = column(); bottomOverlay.setPadding(0,0,0,dp(24)); sheet.addView(bottomOverlay,new android.view.ViewGroup.LayoutParams(-1,-2));
        compactHeader = column(); round(compactHeader);
        CoordinatorLayout.LayoutParams summaryParams=new CoordinatorLayout.LayoutParams(landscape?dp(360):-1,-2);
        summaryParams.gravity=Gravity.TOP|Gravity.START; summaryParams.setMargins(dp(16),dp(16),dp(16),0);
        mapCanvas.addView(compactHeader,summaryParams);
        LinearLayout titleRow = new LinearLayout(this); titleRow.setGravity(Gravity.CENTER_VERTICAL); compactHeader.addView(titleRow);
        mapMenu=icon(titleRow,R.drawable.ic_menu,this::accountMenu); mapMenu.setContentDescription("Меню приложения"); mapMenu.setTooltipText("Меню приложения");
        mapMenu.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        select = button(titleRow,"Трекер",this::openTracker);
        LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(0,-2,1); titleParams.setMargins(dp(8),0,0,0); select.setLayoutParams(titleParams);
        ((MaterialButton)select).setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        select.setTextColor(tone(com.google.android.material.R.attr.colorOnSurface)); select.setTextSize(landscape?16:18); ((MaterialButton)select).setStrokeWidth(0);
        select.setPadding(dp(8),0,dp(8),0);
        select.setGravity(Gravity.START|Gravity.CENTER_VERTICAL); select.setSingleLine(true); select.setEllipsize(android.text.TextUtils.TruncateAt.END);
        compactPower = label(titleRow,"—",14);
        compactState = new LinearLayout(this); compactState.setGravity(Gravity.CENTER_VERTICAL); titleRow.addView(compactState);
        compactMotion = label(compactState,"",13);
        compactAge = label(compactState,"",13);
        for(TextView indicator:new TextView[]{compactPower,compactMotion,compactAge}) {
            indicator.setPadding(dp(6),dp(8),dp(6),dp(8)); indicator.setSingleLine(true);
        }
        compactState.setPadding(0,0,dp(10),0);
        historyDay = button(titleRow,"День ▾",() -> showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Показать маршрут")
            .setItems(new String[]{"Сегодня","Вчера","Выбрать период"},(dialog,index) -> {if(index<2)dayRoute(index);else period();})));
        LinearLayout.LayoutParams dayParams=new LinearLayout.LayoutParams(-2,-2); dayParams.setMargins(0,0,dp(16),0); historyDay.setLayoutParams(dayParams);
        ((MaterialButton)historyDay).setStrokeWidth(0); ((MaterialButton)historyDay).setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
        historyDay.setContentDescription("Выбрать день или период маршрута");
        compactHeader.setPadding(0,0,0,0);
        compactHeader.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {mapInsets();layoutTrackerOverlay();});
        detail = label(bottomOverlay,"Ожидаем координаты",14);
        LinearLayout stateRow = new LinearLayout(this); liveState=stateRow; bottomOverlay.addView(stateRow);
        motionStatus = label(stateRow,"Режим неизвестен",13); motionStatus.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        powerStatus = label(stateRow,"Питание неизвестно",13); powerStatus.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        if(landscape) {
            stateRow.setOrientation(LinearLayout.VERTICAL);
            motionStatus.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            powerStatus.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        }
        telemetry = label(bottomOverlay,"",12); telemetry.setTextColor(tone(com.google.android.material.R.attr.colorOnSurfaceVariant));
        historyActions = column(); compactHeader.addView(historyActions,new LinearLayout.LayoutParams(-1,-2));
        routeButton = button(bottomOverlay,"Выбрать период",this::period); routeButton.setVisibility(View.GONE);
        routeTools = column(); historyActions.addView(routeTools);
        routeTime = label(routeTools,"Выберите период для просмотра маршрута",14);
        routeSeek = new SeekBar(this); routeSeek.setMinimumHeight(dp(48)); routeSeek.setContentDescription("Выбрать точку маршрута по времени");
        routeTools.addView(routeSeek,new LinearLayout.LayoutParams(-1,dp(48)));
        routeTools.setTooltipText("Линия соединяет GPS-точки; разрывы означают отсутствие данных.");
        routeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
            public void onProgressChanged(SeekBar bar,int progress,boolean user) {
                JSONArray point = route.optJSONArray(progress);
                if (point != null) { badge(routeTime,R.drawable.ic_point_time,shortTime(point.optString(2))+" · "+(progress+1)+"/"+route.length(),"Время и номер точки маршрута"); if (mapReady && user) { if (googleMap != null) googleMap.point(progress); else map.evaluateJavascript("routePoint("+progress+")",null); } }
            }
        });
        emptyAdd=button(compactHeader,"Добавить трекер",this::claim);
        deviceActions=column(); deviceActions.setPadding(0,dp(landscape?8:24),0,0); bottomOverlay.addView(deviceActions);
        action(deviceActions,"К трекеру",R.drawable.ic_tracker,this::focusTracker);
        action(deviceActions,"Обновить",R.drawable.ic_refresh,() -> loadDevices(false));
        action(deviceActions,"Переименовать",android.R.drawable.ic_menu_edit,() -> renameTracker(selected));
        action(deviceActions,"Настройки",android.R.drawable.ic_menu_manage,this::trackerSettings);
        action(deviceActions,"Команды",android.R.drawable.ic_menu_send,this::commands);
        action(deviceActions,"SMS",android.R.drawable.ic_dialog_email,() -> sms("",""));
        action(deviceActions,"Диагностика",android.R.drawable.ic_menu_info_details,this::diagnostics);
        MaterialButton remove = action(deviceActions,"Удалить трекер",android.R.drawable.ic_menu_delete,this::deleteTracker);
        remove.setIconTint(android.content.res.ColorStateList.valueOf(tone(androidx.appcompat.R.attr.colorError)));
        remove.setTextColor(tone(androidx.appcompat.R.attr.colorError));
        devicesPage = new ScrollView(this); deviceList = column(); deviceList.setPadding(0,dp(8),0,dp(24)); devicesPage.addView(deviceList); content.addView(devicesPage,new FrameLayout.LayoutParams(-1,-1));
        navigation = landscape?new com.google.android.material.navigationrail.NavigationRailView(this):new BottomNavigationView(this);
        if(landscape) {
            ((com.google.android.material.navigationrail.NavigationRailView)navigation).setMenuGravity(Gravity.CENTER);
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(navigation,(view,insets) -> insets);
            navigation.setPadding(0,0,0,0);
        }
        navigation.setLabelVisibilityMode(com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED);
        navigation.getMenu().add(0,R.id.nav_map,0,"Карта").setIcon(R.drawable.ic_tracker);
        navigation.getMenu().add(0,R.id.nav_history,1,"История").setIcon(R.drawable.ic_route);
        navigation.getMenu().add(0,R.id.nav_devices,2,"Устройства").setIcon(R.drawable.ic_devices);
        if(landscape)root.addView(navigation,new LinearLayout.LayoutParams(dp(96),-1));
        else root.addView(navigation,new LinearLayout.LayoutParams(-1,-2));
        navigation.setOnItemSelectedListener(item -> { showPage(item.getItemId()); return true; });
        selected=restoredDevice; navigation.setSelectedItemId(restoredPage); showPage(restoredPage); openMap(); loadDevices(true); timer.removeCallbacks(refresh); timer.postDelayed(refresh,30000);
    }
    private void setStatus(String text) {
        status.setText(text); status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void showPage(int page) {
        closeTracker();
        currentPage=page;
        setStatus(page==R.id.nav_history && !routeSummary.isEmpty()?routeSummary:syncSummary);
        boolean mapPage=page!=R.id.nav_devices;
        screenTitle.setVisibility(mapPage?View.GONE:View.VISIBLE);
        screenTitle.setText(page==R.id.nav_history?"История":"Устройства");
        ((android.view.ViewGroup)status.getParent()).removeView(status);
        topOverlay.setVisibility(mapPage?View.GONE:View.VISIBLE);
        mapMenu.setVisibility(mapPage?View.VISIBLE:View.GONE);
        if(mapPage)compactHeader.addView(status,new LinearLayout.LayoutParams(-1,-2));
        else topOverlay.addView(status,new LinearLayout.LayoutParams(-1,-2));
        mapCanvas.setVisibility(page==R.id.nav_devices?View.GONE:View.VISIBLE); devicesPage.setVisibility(page==R.id.nav_devices?View.VISIBLE:View.GONE);
        historyActions.setVisibility(page==R.id.nav_history?View.VISIBLE:View.GONE);
        liveState.setVisibility(View.GONE); telemetry.setVisibility(View.VISIBLE);
        compactState.setVisibility(page==R.id.nav_history?View.GONE:View.VISIBLE);
        compactPower.setVisibility(page==R.id.nav_history?View.GONE:View.VISIBLE);
        historyDay.setVisibility(page==R.id.nav_history?View.VISIBLE:View.GONE);
        if(page==R.id.nav_devices)renderDevices();
        else { selection(); draw(false); compactHeader.post(this::mapInsets); }
    }
    private void focusTracker() {
        if(selected.isEmpty())return;
        if(navigation.getSelectedItemId()!=R.id.nav_map)navigation.setSelectedItemId(R.id.nav_map);
        closeTracker();
        if(mapReady) { if(googleMap!=null)googleMap.focus(selected); else map.evaluateJavascript("focusDevice("+JSONObject.quote(selected)+")",null); }
    }
    private void openTracker() {
        if(selected.isEmpty())return;
        if(trackerOverlay!=null) {closeTracker();return;}
        LinearLayout menu=column(); menu.setPadding(0,dp(8),0,dp(8));
        action(menu,"Выбрать трекер",R.drawable.ic_devices,() -> {closeTracker();chooseDevice();});
        for(View item:new View[]{detail,telemetry,deviceActions}) {
            if(item.getParent() instanceof android.view.ViewGroup parent)parent.removeView(item);
            menu.addView(item,new LinearLayout.LayoutParams(-1,-2));
        }
        deviceActions.setPadding(0,dp(8),0,0);
        if(sheet.getParent() instanceof android.view.ViewGroup parent)parent.removeView(sheet);
        sheet.removeAllViews(); sheet.addView(menu,new android.view.ViewGroup.LayoutParams(-1,-2));
        trackerOverlay=new FrameLayout(this);
        trackerOverlay.setElevation(dp(2));
        trackerOverlay.setOnClickListener(v -> closeTracker());
        trackerOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mapCanvas.addView(trackerOverlay,new CoordinatorLayout.LayoutParams(-1,-1));
        sheet.setClickable(true);
        sheet.setElevation(dp(8));
        trackerOverlay.addView(sheet);
        layoutTrackerOverlay();
        sheet.setFocusableInTouchMode(true); sheet.requestFocus(); sheet.post(() -> sheet.scrollTo(0,0));
    }
    private void layoutTrackerOverlay() {
        if(trackerOverlay==null)return;
        int top=compactHeader.getBottom()+dp(8);
        int height=Math.max(0,mapCanvas.getHeight()-top-dp(16));
        sheet.measure(View.MeasureSpec.makeMeasureSpec(compactHeader.getWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.AT_MOST));
        FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(compactHeader.getWidth(),sheet.getMeasuredHeight(),Gravity.TOP|Gravity.START);
        layout.topMargin=top;
        layout.setMarginStart(dp(16));
        sheet.setLayoutParams(layout);
    }
    private void closeTracker() {
        if(trackerOverlay==null)return;
        trackerOverlay.removeView(sheet);
        mapCanvas.removeView(trackerOverlay);
        trackerOverlay=null;
    }
    private void trackerSettings() {
        if(selected.isEmpty()) { Toast.makeText(this,"Сначала добавьте трекер",Toast.LENGTH_SHORT).show(); return; }
        startActivity(new Intent(this,MainActivity.class).putExtra("device_id",selected));
    }
    private void accountMenu() {
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Spurenleser").setItems(new String[]{"Профиль","Настройки приложения"},(d,index) -> {if(index==0)profile();else applicationSettings();}));
    }
    private void renderDevices() {
        deviceList.removeAllViews();
        if(devices.isEmpty()) {
            label(deviceList,"Добавьте первый трекер",20);
            label(deviceList,"Подключите его по Bluetooth, чтобы видеть положение на карте.",14);
            button(deviceList,"Добавить трекер",this::claim); return;
        }
        LinearLayout row=null;
        for(int index=0;index<devices.size();index++) {
            JSONObject device=devices.get(index); String id=device.optString("id");
            if(!landscape || index%2==0) {row=new LinearLayout(this);deviceList.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            LinearLayout card=column(); card.setPadding(0,dp(4),0,dp(8));
            android.graphics.drawable.GradientDrawable background=new android.graphics.drawable.GradientDrawable();
            background.setColor(tone(com.google.android.material.R.attr.colorSurfaceContainerLow)); background.setCornerRadius(dp(16));
            background.setStroke(dp(1),tone(id.equals(selected)?androidx.appcompat.R.attr.colorPrimary:com.google.android.material.R.attr.colorOutlineVariant)); card.setBackground(background);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(dp(8),dp(6),dp(8),dp(6));row.addView(card,params);
            LinearLayout heading=new LinearLayout(this); heading.setGravity(Gravity.CENTER_VERTICAL);card.addView(heading);
            MaterialButton title=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
            title.setStrokeWidth(0);title.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.TRANSPARENT));
            title.setText(name(device));title.setAllCaps(false);title.setTextSize(16);title.setTextColor(tone(com.google.android.material.R.attr.colorOnSurface));
            title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            title.setIconResource(R.drawable.ic_tracker);title.setIconSize(dp(24));title.setIconTint(android.content.res.ColorStateList.valueOf(tone(androidx.appcompat.R.attr.colorPrimary)));
            title.setContentDescription(name(device)+". Открыть на карте");title.setOnClickListener(v -> showDeviceOnMap(id));
            heading.addView(title,new LinearLayout.LayoutParams(0,dp(56),1));
            ImageButton more=icon(heading,R.drawable.ic_more,() -> deviceMenu(device));
            more.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));more.setContentDescription("Действия: "+name(device));more.setTooltipText("Действия");
            LinearLayout indicators=new LinearLayout(this);indicators.setGravity(Gravity.CENTER_VERTICAL);card.addView(indicators);
            JSONObject point=positions.get(id),battery=batteries.get(id),data=battery==null?null:battery.optJSONObject("data");
            TextView age=label(indicators,"",13);age.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
            String ageText=point==null?"Нет точки":positionAge(point);
            badge(age,R.drawable.ic_point_time,ageText,point==null?"Координат пока нет":"Последняя координата: "+ageText);
            boolean external=data!=null && (data.optString("power_source").equals("external") || data.optBoolean("external_power",false));
            int percent=data==null?-1:data.optInt("battery_percent",-1);
            TextView power=label(indicators,"",13);badge(power,external?R.drawable.ic_power_plug:R.drawable.ic_battery,percent<0?"—":"≈"+percent+"%",powerText(battery));
        }
        if(landscape && devices.size()%2!=0)row.addView(new View(this),new LinearLayout.LayoutParams(0,0,1));
    }
    private void showDeviceOnMap(String id) {
        selectDevice(id);selection();draw(false);navigation.setSelectedItemId(R.id.nav_map);focusTracker();
    }
    private void deviceMenu(JSONObject device) {
        String id=device.optString("id");
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle(name(device)).setItems(new String[]{"На карте","Переименовать","Настройки","Команды","SMS","Диагностика","Удалить трекер"},(dialog,index) -> {
            if(index==1) {
                renameTracker(id);
                return;
            }
            selectDevice(id);
            selection();renderDevices();
            switch(index) {
                case 0 -> showDeviceOnMap(id);
                case 2 -> trackerSettings();
                case 3 -> commands();
                case 4 -> sms("","");
                case 5 -> diagnostics();
                case 6 -> deleteTracker();
                default -> { }
            }
        }));
    }
    private void renameTracker(String id) {
        JSONObject device=devices.stream().filter(item -> id.equals(item.optString("id"))).findFirst().orElse(null);
        if(device==null)return;
        LinearLayout form=column();
        form.setPadding(dp(24),dp(8),dp(24),0);
        TextInputLayout input=new TextInputLayout(this);
        input.setHint("Название трекера");
        input.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        TextInputEditText name=new TextInputEditText(input.getContext());
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setSingleLine(true);
        name.setText(device.optString("name"));
        name.setSelectAllOnFocus(true);
        input.addView(name,new LinearLayout.LayoutParams(-1,-2));
        form.addView(input,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("Переименовать трекер").setView(form)
                .setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(ignored -> {
            Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button cancel=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            name.requestFocus();
            save.setOnClickListener(view -> {
                String value=name.getText().toString().trim();
                if(value.isEmpty() || value.getBytes(StandardCharsets.UTF_8).length>100) {
                    input.setError(value.isEmpty()?"Введите название.":"Сократите название до 100 байт.");
                    return;
                }
                if(loading) {
                    input.setError("Дождитесь загрузки данных и повторите.");
                    return;
                }
                input.setError(null);
                save.setEnabled(false);
                cancel.setEnabled(false);
                name.setEnabled(false);
                dialog.setCancelable(false);
                run(session -> {
                    JSONObject renamed=api.request("POST","/v1/devices/"+encode(id)+"/name",session,new JSONObject().put("name",value));
                    return () -> {
                        for(int index=0;index<devices.size();index++) {
                            if(id.equals(devices.get(index).optString("id"))) {
                                devices.set(index,renamed);
                                break;
                            }
                        }
                        selection();
                        if(currentPage==R.id.nav_devices)renderDevices();
                        draw(false);
                        dialog.dismiss();
                    };
                },error -> {
                    String message="Не удалось сохранить название. Повторите попытку.";
                    if(error instanceof BackendClient.Failure failure) {
                        if(failure.status==404)message="Трекер больше недоступен.";
                        else if(failure.code.equals("invalid_device_name"))message="Введите название длиной до 100 байт.";
                    }
                    input.setError(message);
                    save.setEnabled(true);
                    cancel.setEnabled(true);
                    name.setEnabled(true);
                    dialog.setCancelable(true);
                });
            });
        });
        showProtectedDialog(dialog);
    }
    private void diagnostics() {
        if(selected.isEmpty())return;
        String device=selected;
        run(session -> {
            JSONArray events=api.request("GET","/v1/devices/"+encode(device)+"/diagnostics?limit=20",session,null).optJSONArray("events");
            StringBuilder text=new StringBuilder();
            if(events!=null)for(int i=0;i<events.length();i++) {JSONObject event=events.getJSONObject(i);text.append(time(event.optString("received_at"))).append(" · ").append(diagnosticText(event)).append("\n\n");}
            return () -> showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Диагностика трекера").setMessage(text.length()==0?"Диагностических событий пока нет.":text.toString()).setPositiveButton("Закрыть",null));
        });
    }
    private String diagnosticText(JSONObject event) {
        JSONObject data=event.optJSONObject("data"); if(data==null)return "Событие устройства";
        return switch(event.optString("type")) {
            case "power_change" -> data.optString("to").equals("external")?"Подключено внешнее питание":"Изменён источник питания: "+(data.optString("to").equals("battery")?"аккумулятор":"неизвестен");
            case "boot" -> "Запуск устройства · прошивка "+data.optString("firmware","неизвестна");
            case "modem_recovery" -> "Восстановление связи · "+(data.optString("phase").equals("start")?"начато":data.optBoolean("at_ready")?"модем отвечает":"модем не ответил");
            case "upload_status" -> "Отправка данных · "+(data.optInt("result")==1?"подтверждено событий: "+data.optInt("acknowledged"):"подтверждения нет, повтор через "+data.optInt("next_retry_seconds")+" с");
            case "diagnostics" -> data.optString("stage").equals("sleep")?"Сон · "+data.optInt("seconds")+" с":"Поиск GPS: "+data.optInt("gnss_search_ms")/1000+" с · "+(data.optBoolean("queue_valid")?"в очереди "+data.optInt("queue_records")+" событий":"размер очереди неизвестен");
            default -> "Событие устройства";
        };
    }
    private void round(View view) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable(); background.setColor(tone(com.google.android.material.R.attr.colorSurface)); background.setCornerRadius(dp(20)); view.setBackground(background); view.setElevation(dp(1));
    }
    private void describe(View view,String text) {
        view.setContentDescription(text); view.setTooltipText(text); LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(56),dp(56)); params.setMargins(dp(3),0,dp(3),0); view.setLayoutParams(params);
    }
    private void applicationSettings() {
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Настройки приложения").setItems(new String[]{"Провайдер карты", "Сервер приложения", "Вход по отпечатку · " + (AppLock.enabled(this) ? "Включён" : "Выключен"), "О карте и данных"},(dialog,index)->{
            if(index==0)providers();
            else if(index==1)serverSettings();
            else if(index==2)startActivity(new Intent(this,UnlockActivity.class).putExtra(UnlockActivity.CHANGE_SETTING,true));
            else showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Карта и данные").setMessage("Для подложки нужен интернет. Отображается последняя полученная точка, её время указано под списком трекеров. Обновление каждые 30 секунд при открытом экране. Разрывы маршрута означают паузы между точками более 30 минут. Линия соединяет GPS-точки и не является построенным автомобильным маршрутом. Параметры самого устройства находятся в разделе «Настройки трекера».").setPositiveButton("Понятно",null));
        }));
    }
    private void sms(String before,String id) {
        if(selected.isEmpty()){Toast.makeText(this,"Сначала выберите трекер",Toast.LENGTH_SHORT).show();return;}
        String device=selected;
        run(session -> {
            JSONObject page=api.request("GET","/v1/devices/"+encode(device)+"/sms?before="+encode(before)+"&id="+encode(id),session,null);
            JSONArray items=page.getJSONArray("messages");String[] labels=new String[items.length()];
            for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);String text=item.optString("text");labels[i]=item.optString("sender","Неизвестный отправитель")+" · "+item.optString("received_at")+"\n"+text.substring(0,Math.min(text.length(),90));}
            return () -> {AlertDialog.Builder dialog=new MaterialAlertDialogBuilder(this).setTitle("SMS трекера");
                if(labels.length==0)dialog.setMessage("Полученных сообщений пока нет.");else dialog.setItems(labels,(d,index)->{JSONObject item=items.optJSONObject(index);String part=item.optInt("total",1)>1?"Часть "+item.optInt("part")+" из "+item.optInt("total")+"\n\n":"";showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle(item.optString("sender","SMS")).setMessage(part+item.optString("text")).setPositiveButton("Закрыть",null));});
                if(!page.optString("next_before").isEmpty())dialog.setNeutralButton("Более ранние",(d,w)->sms(page.optString("next_before"),page.optString("next_id")));
                showProtectedDialog(dialog.setNegativeButton("Закрыть",null));};
        });
    }
    private void deleteTracker() {
        if(selected.isEmpty())return;String device=selected;
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Удалить трекер?").setMessage("Будут удалены трекер "+device+", все его координаты, SMS и команды. Сервер перестанет принимать данные с его текущим ключом. Для повторного добавления потребуется подготовить новый ключ устройства. Это действие нельзя отменить.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->run(session->{api.request("DELETE","/v1/devices/"+encode(device),session,null);return ()->{selectDevice("");selection();draw(false);loadDevices(true);};})));
    }
    private void commands() {
        if(selected.isEmpty()){Toast.makeText(this,"Сначала выберите трекер",Toast.LENGTH_SHORT).show();return;}
        String device=selected;
        run(session -> {
            JSONArray items=api.request("GET","/v1/devices/"+encode(device)+"/commands",session,null).optJSONArray("commands");
            StringBuilder history=new StringBuilder("Доставка при следующем подключении трекера.\n");
            if(items!=null)for(int i=items.length()-1;i>=0;i--){JSONObject item=items.getJSONObject(i);String state=item.optString("state");history.append("\n").append(item.optString("text")).append(" — ").append(state.equals("queued")?"ожидает доставки":state.equals("completed")?"выполнена":"ошибка").append("\n").append(item.optString("result")).append("\n");}
            return () -> showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Команды трекеру").setMessage(history.toString()).setPositiveButton("Новая команда",(d,w)->chooseCommand(device)).setNeutralButton("Обновить",(d,w)->commands()).setNegativeButton("Закрыть",null));
        });
    }
    private void chooseCommand(String device) {
        String[] commands={"STATUS","LOC","GET CONFIG","GET NETWORK"};
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Отправить команду").setItems(new String[]{"Состояние","Последние координаты","Настройки трекера","Сетевые настройки"},(d,index)->enqueueCommand(device,commands[index])));
    }

    private void enqueueCommand(String device,String text) {
        run(session -> {api.request("POST","/v1/devices/"+encode(device)+"/commands",session,new JSONObject().put("text",text));return () -> {Toast.makeText(this,"Команда в очереди. Результат появится после связи с трекером.",Toast.LENGTH_LONG).show();commands();};});
    }
    private void serverSettings() {
        LinearLayout form=column();EditText url=field(form,"Адрес сервера приложения",false);url.setText(BackendClient.BASE_URL);
        label(form,"Сеансы входа хранятся отдельно для каждого сервера. Для другого сервера может потребоваться вход и подготовка устройства. Уже добавленные трекеры меняют адрес отдельно через Bluetooth.",14);
        AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("Сервер приложения").setView(scroll(form)).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(v->dialog.getButton(-1).setOnClickListener(b->{try {
            String normalized=BackendClient.normalizeServer(url.getText().toString());
            if(!normalized.equals(BackendClient.BASE_URL) || !getSharedPreferences("service",MODE_PRIVATE).contains("url")) {
                getSharedPreferences("service",MODE_PRIVATE).edit().putString("url",normalized).commit();
                BackendClient.BASE_URL=normalized;dialog.dismiss();recreate();
            }else dialog.dismiss();
        }catch(IllegalArgumentException e){url.setError(e.getMessage());}}));showProtectedDialog(dialog);
    }
    private boolean googleConfigured() {
        try { Bundle metadata = getPackageManager().getApplicationInfo(getPackageName(),android.content.pm.PackageManager.GET_META_DATA).metaData; return metadata!=null && !metadata.getString("com.google.android.geo.API_KEY","").isBlank(); }
        catch(android.content.pm.PackageManager.NameNotFoundException error) { return false; }
    }
    private void providers() {
        boolean google = getSharedPreferences("map_settings",MODE_PRIVATE).getBoolean("google",false);
        showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Провайдер карты").setSingleChoiceItems(new String[]{"OpenStreetMap", "Google Maps"},google?1:0,(dialog,index) -> {
            if(index==1 && !googleConfigured()) {
                dialog.dismiss(); showProtectedDialog(new MaterialAlertDialogBuilder(this).setTitle("Google Maps пока недоступна").setMessage("Google Maps ещё не подключена к этому приложению. Пока используйте OpenStreetMap — трекеры и маршруты доступны на ней.").setPositiveButton("Понятно",null)); return;
            }
            if(index==1 && com.google.android.gms.common.GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)!=com.google.android.gms.common.ConnectionResult.SUCCESS) {
                dialog.dismiss(); showProtectedDialog(new MaterialAlertDialogBuilder(this).setMessage("Для Google Maps нужны актуальные сервисы Google Play. OpenStreetMap продолжает работать.").setPositiveButton("Понятно",null)); return;
            }
            getSharedPreferences("map_settings",MODE_PRIVATE).edit().putBoolean("google",index==1).apply(); dialog.dismiss(); openMap();
        }).setNegativeButton("Закрыть",null));
    }
    private void closeMap() {
        mapReady=false;
        if(map!=null) { if(map.getParent() instanceof android.view.ViewGroup parent)parent.removeView(map); map.destroy(); map=null; }
        if(googleMap!=null) { if(googleMap.view.getParent() instanceof android.view.ViewGroup parent)parent.removeView(googleMap.view); if(resumed)googleMap.pause(); if(started)googleMap.stop(); googleMap.destroy(); googleMap=null; }
    }
    private void openMap() {
        closeMap(); mapFrame.removeAllViews();
        boolean useGoogle=getSharedPreferences("map_settings",MODE_PRIVATE).getBoolean("google",false) && googleConfigured();
        if(useGoogle) {
            googleMap=new GoogleTrackerMap(this,() -> { mapReady=true; mapInsets(); draw(true); }); mapFrame.addView(googleMap.view,new FrameLayout.LayoutParams(-1,-1));
            if(started)googleMap.start(); if(resumed)googleMap.resume();
        } else { map=new WebView(this); mapFrame.addView(map,new FrameLayout.LayoutParams(-1,-1)); configureMap(); }
    }
    private void mapInsets() {
        if(!mapReady || topOverlay==null)return;
        int top=compactHeader.getHeight()+dp(32),bottom=dp(16);
        if(googleMap!=null)googleMap.padding(top,bottom);
        else if(map!=null)map.evaluateJavascript("setInsets("+(top/getResources().getDisplayMetrics().density)+","+(bottom/getResources().getDisplayMetrics().density)+")",null);
    }
    @SuppressLint("SetJavaScriptEnabled")
    private void configureMap() {
        mapReady = false;
        WebSettings settings = map.getSettings(); settings.setJavaScriptEnabled(true); settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString(settings.getUserAgentString()+" SpurenleserAndroid/0.6 (+https://tracker.pmat.pp.ua)");
        CookieManager.getInstance().setAcceptThirdPartyCookies(map,false);
        map.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                android.net.Uri uri = request.getUrl();
                if ("tracker.pmat.pp.ua".equals(uri.getHost()) && uri.getPath() != null && uri.getPath().startsWith("/app-map/")) {
                    String name = uri.getLastPathSegment();
                    if (Arrays.asList("index.html","leaflet.js","leaflet.css").contains(name)) {
                        try { return new WebResourceResponse(name.endsWith("js") ? "application/javascript" : name.endsWith("css") ? "text/css" : "text/html", "UTF-8", getAssets().open("map/"+name)); }
                        catch (java.io.IOException error) { return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0])); }
                    }
                }
                if ("https".equals(uri.getScheme()) && "tile.openstreetmap.org".equals(uri.getHost())) return null;
                return new WebResourceResponse("text/plain","UTF-8",new java.io.ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if ("https".equals(request.getUrl().getScheme()) && "www.openstreetmap.org".equals(request.getUrl().getHost())) startActivity(new Intent(Intent.ACTION_VIEW,request.getUrl()));
                return true;
            }
            @Override public void onPageFinished(WebView view,String url) { if (view == map) { mapReady = true; mapInsets(); draw(true); } }
        });
        map.loadUrl("https://tracker.pmat.pp.ua/app-map/index.html");
    }
    private void draw(boolean fit) {
        if (!mapReady) return;
        JSONArray markers = new JSONArray();
        for (JSONObject device : devices) {
            JSONObject event = positions.get(device.optString("id"));
            if (event == null) continue;
            try {
                JSONObject data = event.getJSONObject("data");
                markers.put(new JSONObject().put("id",device.getString("id")).put("name",name(device)).put("lat",data.getDouble("latitude")).put("lon",data.getDouble("longitude")));
            } catch (JSONException ignored) { }
        }
        JSONArray visibleRoute=currentPage==R.id.nav_history?route:new JSONArray();
        int cursor=visibleRoute.length()>0?routeSeek.getProgress():-1;
        if (googleMap!=null) { googleMap.render(markers,selected,visibleRoute,fit,cursor); return; }
        map.evaluateJavascript("render("+markers+","+JSONObject.quote(selected)+","+visibleRoute+","+fit+","+cursor+")",null);
    }
    private String name(JSONObject device) { return device.optString("name", "").isBlank() ? device.optString("id") : device.optString("name"); }
    private interface Work { Runnable execute(String session) throws Exception; }
    private void run(Work work) {
        run(work,error -> setStatus(error instanceof BackendClient.Failure failure && failure.code.equals("claim_unavailable")
                ? "Проверьте код: трекер не найден или уже принадлежит аккаунту."
                : "Не удалось загрузить данные. Проверьте интернет и нажмите ↻."));
    }
    private void run(Work work, Consumer<Exception> onError) {
        if (loading || token.isEmpty()) return;
        loading = true; int requestGeneration = generation; String session = token;
        worker.execute(() -> {
            try {
                Runnable result = work.execute(session);
                runOnUiThread(() -> { if (!closed && generation == requestGeneration) { loading = false; result.run(); } });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (closed || generation != requestGeneration) return;
                    loading = false;
                    if (error instanceof BackendClient.Failure failure && failure.status == 401) {
                        new KeyStore(this,"spurenleser-account-v1","account_session").remove(BackendClient.BASE_URL); login();
                        Toast.makeText(this,"Сеанс истёк. Войдите снова.",Toast.LENGTH_LONG).show();
                    } else onError.accept(error);
                });
            }
        });
    }
    private String encode(String text) { return android.net.Uri.encode(text); }
    private void loadDevices(boolean fit) {
        run(session -> {
            List<JSONObject> fetched = new ArrayList<>(); Map<String,JSONObject> points = new HashMap<>(); Map<String,JSONObject> power = new HashMap<>(); String after = "";
            do {
                JSONObject page = api.request("GET","/v1/devices?after="+encode(after),session,null);
                JSONArray rows = page.getJSONArray("devices");
                for (int i=0;i<rows.length();i++) fetched.add(rows.getJSONObject(i));
                after = page.optString("next_cursor", "");
            } while (!after.isEmpty() && !closed && !Thread.currentThread().isInterrupted());
            for (JSONObject device : fetched) {
                if (closed || Thread.currentThread().isInterrupted()) return () -> { };
                try { points.put(device.getString("id"),api.request("GET","/v1/devices/"+device.getString("id")+"/position",session,null)); }
                catch (BackendClient.Failure failure) { if (failure.status != 404) throw failure; }
                try { power.put(device.getString("id"),api.request("GET","/v1/devices/"+device.getString("id")+"/battery",session,null)); }
                catch (BackendClient.Failure failure) { if (failure.status != 404) throw failure; }
            }
            return () -> {
                devices.clear(); devices.addAll(fetched); positions.clear(); positions.putAll(points); batteries.clear(); batteries.putAll(power);
                if (devices.stream().noneMatch(d -> d.optString("id").equals(selected))) selectDevice(devices.isEmpty() ? "" : devices.get(0).optString("id"));
                syncSummary=devices.isEmpty() ? "Пока нет трекеров. Добавьте первый по Bluetooth." : "";
                setStatus(syncSummary);
                selection(); if (currentPage==R.id.nav_history && !routeSummary.isEmpty()) setStatus(routeSummary); if(currentPage==R.id.nav_devices)renderDevices(); draw(fit);
                if(restoreTracker && !selected.isEmpty()) {restoreTracker=false;openTracker();}
                if(restoreRoute && !selected.isEmpty()) {restoreRoute=false;loadRoute();}
            };
        });
    }
    private void selectDevice(String id) {
        if(selected.equals(id))return;
        selected=id;
        clearRoute();
        restoreRoute=false;
    }
    private void clearRoute() {
        route=new JSONArray();
        routeSummary="";
        if(routeTools!=null)routeTools.setVisibility(View.GONE);
    }
    private void selection() {
        routeTools.setVisibility(currentPage==R.id.nav_history && route.length()>0 ? View.VISIBLE : View.GONE);
        routeButton.setEnabled(!selected.isEmpty()); historyDay.setEnabled(!selected.isEmpty()); select.setEnabled(!devices.isEmpty());
        JSONObject device = devices.stream().filter(d -> d.optString("id").equals(selected)).findFirst().orElse(null);
        select.setText(device == null ? "Нет трекеров" : name(device)+" ›");
        emptyAdd.setVisibility(device==null?View.VISIBLE:View.GONE); deviceActions.setVisibility(device==null?View.GONE:View.VISIBLE);
        JSONObject point = positions.get(selected), battery=batteries.get(selected);
        detail.setText(device==null?"Добавьте устройство, чтобы видеть его на карте":point==null?"Координат пока нет":positionText(point));
        detail.setVisibility(View.VISIBLE);
        powerStatus.setText(powerText(battery));
        JSONObject data=battery==null?null:battery.optJSONObject("data");
        String mode=data==null?"":data.optString("tracking_mode");
        motionStatus.setText(switch(mode) {case "moving" -> "В движении";case "stationary" -> "На месте";case "energy_save" -> "Энергосбережение";default -> "Режим неизвестен";});
        boolean external=data!=null && (data.optString("power_source").equals("external") || data.optBoolean("external_power",false));
        int percent=data==null?-1:data.optInt("battery_percent",-1);
        badge(compactPower,external?R.drawable.ic_power_plug:R.drawable.ic_battery,percent<0?"—":"≈"+percent+"%",powerText(battery));
        badge(compactMotion,mode.equals("moving")?R.drawable.ic_motion:mode.equals("stationary")?R.drawable.ic_stationary:mode.equals("energy_save")?R.drawable.ic_energy_save:R.drawable.ic_mode_unknown,"",motionStatus.getText().toString());
        compactMotion.setVisibility(mode.equals("moving") || mode.equals("stationary") || mode.equals("energy_save")?View.VISIBLE:View.GONE);
        String age=point==null?"Нет точки":positionAge(point);
        badge(compactAge,R.drawable.ic_point_time,age.replace(" назад", ""),point==null?"Координат пока нет":"Последняя координата: "+age);
        String received=latestReceived(point,battery);
        String receivedAge=received.isEmpty()?"—":timestampAge(received);
        badge(telemetry,R.drawable.ic_refresh,"Данные · "+receivedAge,"Телеметрия получена: "+receivedAge);
    }
    private void badge(TextView view,int icon,String text,String description) {
        android.graphics.drawable.Drawable drawable=androidx.appcompat.content.res.AppCompatResources.getDrawable(this,icon).mutate();
        drawable.setTint(tone(com.google.android.material.R.attr.colorOnSurfaceVariant)); drawable.setBounds(0,0,dp(20),dp(20));
        view.setCompoundDrawablesRelative(drawable,null,null,null); view.setCompoundDrawablePadding(dp(6));
        view.setText(text); view.setContentDescription(description); view.setTooltipText(description);
    }
    private String positionText(JSONObject event) {
        return "Координата · "+positionAge(event);
    }
    private String positionAge(JSONObject event) { return timestampAge(event.optString("recorded_at")); }
    private String timestampAge(String timestamp) {
        try {
            long seconds=Duration.between(Instant.parse(timestamp),Instant.now()).getSeconds();
            return seconds<0?"Проверьте время":seconds<60?"< 1 мин назад":seconds<3600?seconds/60+" мин назад":seconds<86400?seconds/3600+" ч назад":seconds/86400+" дн назад";
        } catch(Exception ignored) {return "Время неизвестно";}
    }
    private String latestReceived(JSONObject first,JSONObject second) {
        String a=first==null?"":first.optString("received_at"),b=second==null?"":second.optString("received_at");
        try { return a.isEmpty()?b:b.isEmpty()?a:Instant.parse(a).isAfter(Instant.parse(b))?a:b; }catch(Exception ignored){return "";}
    }
    private String powerText(JSONObject event) {
        JSONObject data=event==null?null:event.optJSONObject("data");
        if(data==null)return "Питание неизвестно";
        int percent=data.optInt("battery_percent",-1);
        boolean external=data.optString("power_source").equals("external") || data.optBoolean("external_power",false);
        if(external)return "Внешнее питание"+(percent<0?" · заряд неизвестен":" · ≈"+percent+"%");
        return percent<0?"Заряд неизвестен":"Аккумулятор ≈"+percent+"%";
    }
    private String shortTime(String value) {
        return DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(value));
    }
    private String time(String value) {
        try { return DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.parse(value)); }
        catch (Exception error) { return "время неизвестно"; }
    }
    private void chooseDevice() {
        LinearLayout layout = column(); EditText search = new EditText(this); search.setHint("Найти по имени или ID"); search.setSingleLine(true); layout.addView(search);
        ListView list = new ListView(this); layout.addView(list,new LinearLayout.LayoutParams(-1,dp(300)));
        List<JSONObject> visible = new ArrayList<>(devices); ArrayAdapter<String> adapter = new ArrayAdapter<>(this,android.R.layout.simple_list_item_1); list.setAdapter(adapter);
        Runnable update = () -> {
            visible.clear(); adapter.clear(); String query = search.getText().toString().toLowerCase(Locale.ROOT);
            for (JSONObject d : devices) if ((name(d)+d.optString("id")).toLowerCase(Locale.ROOT).contains(query)) {
                visible.add(d); JSONObject point = positions.get(d.optString("id"));
                adapter.add(name(d)+" · "+(point == null ? "нет координат" : time(point.optString("recorded_at"))));
            }
        }; update.run();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) { update.run(); }
            public void afterTextChanged(android.text.Editable s) { }
        });
        AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Выберите трекер").setView(layout).setNegativeButton("Закрыть",null).create();
        list.setOnItemClickListener((parent,view,index,id) -> { selectDevice(visible.get(index).optString("id")); showPage(currentPage); if (mapReady) { if(googleMap!=null)googleMap.focus(selected); else map.evaluateJavascript("focusDevice("+JSONObject.quote(selected)+")",null); } dialog.dismiss(); }); showProtectedDialog(dialog);
    }
    private EditText field(LinearLayout parent,String text,boolean secret) {
        TextView caption = label(parent,text,14); EditText view = new EditText(this); view.setId(View.generateViewId()); caption.setLabelFor(view.getId()); view.setSingleLine(true); view.setSaveEnabled(false); view.setMinHeight(dp(48));
        view.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0)); parent.addView(view); return view;
    }
    private ScrollView scroll(View content) { ScrollView scroll = new ScrollView(this); scroll.addView(content); return scroll; }
    private void claim() { startActivityForResult(new Intent(this,AddDeviceActivity.class),42); }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==42 && result==RESULT_OK && data!=null) {selectDevice(data.getStringExtra("device_id"));loadDevices(true);}
    }
    private void dayRoute(int daysAgo) {
        if(selected.isEmpty())return;
        if(loading) {Toast.makeText(this,"Дождитесь загрузки данных",Toast.LENGTH_SHORT).show();return;}
        from=LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant();
        to=daysAgo==0?Instant.now():LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant();
        loadRoute();
    }
    private void period() {
        LinearLayout form = column();
        label(form,"Период · "+ZoneId.systemDefault()+"\nДо 31 дня. Конец периода не включается.",14);
        Button start = button(form,"С: "+time(from.toString()),() -> { }); Button end = button(form,"До: "+time(to.toString()),() -> { });
        start.setOnClickListener(v -> pickTime(from,value -> { from=value; start.setText("С: "+time(from.toString())); }));
        end.setOnClickListener(v -> pickTime(to,value -> { to=value; end.setText("До: "+time(to.toString())); }));
        button(form,"Последние 24 часа",() -> { to=Instant.now(); from=to.minus(Duration.ofDays(1)); start.setText("С: "+time(from.toString())); end.setText("До: "+time(to.toString())); });
        AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle("Маршрут выбранного трекера").setView(scroll(form)).setNegativeButton("Закрыть",null).setNeutralButton("Очистить",(d,w) -> { clearRoute(); showPage(currentPage); }).setPositiveButton("Показать",null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(button -> {
            if (!to.isAfter(from) || Duration.between(from,to).compareTo(Duration.ofDays(31))>0) { Toast.makeText(this,"Выберите период от начала до конца, не более 31 дня",Toast.LENGTH_LONG).show(); return; }
            if (loading) { Toast.makeText(this,"Дождитесь загрузки данных",Toast.LENGTH_SHORT).show(); return; }
            dialog.dismiss(); loadRoute();
        })); showProtectedDialog(dialog);
    }
    private void pickTime(Instant initial,java.util.function.Consumer<Instant> result) {
        ZonedDateTime date = initial.atZone(ZoneId.systemDefault());
        showProtectedDialog(new DatePickerDialog(this,(view,y,m,d) -> showProtectedDialog(new TimePickerDialog(this,(clock,h,min) -> result.accept(LocalDateTime.of(y,m+1,d,h,min).atZone(ZoneId.systemDefault()).toInstant()),date.getHour(),date.getMinute(),true)),date.getYear(),date.getMonthValue()-1,date.getDayOfMonth()));
    }
    private void loadRoute() {
        String device = selected; Instant rangeStart = from, rangeEnd = to;
        clearRoute(); setStatus("Загрузка маршрута…"); draw(false);
        run(session -> {
            JSONArray points = new JSONArray(); String cursor = "";
            do {
                JSONObject page = api.request("GET","/v1/devices/"+device+"/history?from="+encode(rangeStart.toString())+"&to="+encode(rangeEnd.toString())+"&limit=100&cursor="+encode(cursor),session,null);
                JSONArray events = page.getJSONArray("events");
                for (int i=0;i<events.length();i++) { JSONObject event=events.getJSONObject(i), data=event.getJSONObject("data"); points.put(new JSONArray().put(data.getDouble("latitude")).put(data.getDouble("longitude")).put(event.getString("recorded_at"))); }
                cursor = page.optString("next_cursor","");
            } while (!cursor.isEmpty() && points.length()<10000 && !closed && !Thread.currentThread().isInterrupted());
            boolean truncated = !cursor.isEmpty();
            return () -> {
                if (!selected.equals(device)) return;
                route = points; routeTools.setVisibility(points.length()>0 ? View.VISIBLE : View.GONE); routeSeek.setMax(Math.max(0,points.length()-1)); routeSeek.setProgress(0);
                if (points.length()>0) badge(routeTime,R.drawable.ic_point_time,shortTime(points.optJSONArray(0).optString(2))+" · 1/"+points.length(),"Время и номер точки маршрута");
                draw(true);
                routeSummary = points.length()==0 ? "За выбранный период точек нет." : "Маршрут: "+points.length()+" точек"+(truncated ? " · показаны первые 10 000, сократите период" : "");
                if(currentPage==R.id.nav_history)setStatus(routeSummary);
                selection();
            };
        });
    }
    private void profile() {
        timer.removeCallbacks(refresh);
        ScrollView scroll = new ScrollView(this); LinearLayout form = column(); form.setPadding(dp(16),0,dp(16),dp(16)); scroll.addView(form);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this).setView(scroll).setNegativeButton("Закрыть",null).create();
        AccountPanel panel = new AccountPanel(this,form,true,value -> { if (!token.equals(value)) { token=value; generation++; loading=false; } },() -> { dialog.dismiss(); login(); });
        profilePanel = panel; dialog.setOnDismissListener(d -> { panel.close(); profilePanel = null; if (!token.isEmpty() && resumed) timer.postDelayed(refresh,30000); }); showProtectedDialog(dialog);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("destination",currentPage); state.putString("selected_device",selected);
        state.putLong("history_from",from.toEpochMilli()); state.putLong("history_to",to.toEpochMilli());
        state.putBoolean("restore_route",route.length()>0);
        state.putBoolean("tracker_open",trackerOverlay!=null);
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() { if(trackerOverlay!=null) {closeTracker();return;} if (account!=null && account.back())return; if(!token.isEmpty() && navigation!=null) { if(currentPage!=R.id.nav_map) {navigation.setSelectedItemId(R.id.nav_map);return;} } super.onBackPressed(); }
    @Override protected void onStart() { super.onStart(); started=true; if(googleMap!=null)googleMap.start(); }
    @Override protected void onStop() { if(googleMap!=null)googleMap.stop(); started=false; super.onStop(); }
    @Override public void onLowMemory() { super.onLowMemory(); if(googleMap!=null)googleMap.lowMemory(); }
    @Override protected void onResume() { super.onResume(); resumed=true; if (!token.isEmpty()) { if (!hasSession(this)) login(); else { timer.removeCallbacks(refresh); timer.postDelayed(refresh,30000); } } if(map!=null)map.onResume(); if(googleMap!=null)googleMap.resume(); }
    @Override protected void onPause() { if(googleMap!=null)googleMap.pause(); resumed=false; timer.removeCallbacks(refresh); if(map!=null)map.onPause(); super.onPause(); }
    @Override protected void onDestroy() { closed=true; closeTracker(); generation++; timer.removeCallbacks(refresh); if(account!=null)account.close(); if(profilePanel!=null)profilePanel.close(); closeMap(); worker.shutdownNow(); super.onDestroy(); }
}
