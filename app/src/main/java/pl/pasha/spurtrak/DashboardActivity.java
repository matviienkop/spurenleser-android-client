package pl.pasha.spurtrak;

import android.annotation.SuppressLint;
import android.app.*;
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

public final class DashboardActivity extends Activity {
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
    private GoogleTrackerMap googleMap;
    private boolean started;
    private WebView map;
    private AccountPanel account, profilePanel;
    private String token = "", selected = "";
    private volatile boolean closed;
    private boolean loading, mapReady, resumed;
    private String routeSummary = "", routePeriod = "";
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
            String value = new KeyStore(context, "spurtrak-account-v1", "account_session").load(BackendClient.BASE_URL);
            return value != null && Instant.parse(new JSONObject(value).getString("expires_at")).isAfter(Instant.now());
        } catch (Exception error) { return false; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        if(!getSharedPreferences("service",MODE_PRIVATE).contains("url")) {
            root();label(root,"Сервер Spurtrak",28);label(root,"Сначала укажите сервер, на котором находится ваш аккаунт.",16);button(root,"Указать адрес сервера",this::serverSettings);serverSettings();
        }else login();
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private void root() {
        root = column(); root.setBackgroundColor(Color.rgb(245,248,247)); setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()); return insets;
        });
    }
    private TextView label(LinearLayout parent, String value, int size) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(Color.rgb(24,49,47));
        view.setPadding(dp(16),dp(6),dp(16),dp(6)); parent.addView(view); return view;
    }
    private Button button(LinearLayout parent, String value, Runnable action) {
        Button view = new Button(this); view.setText(value); view.setAllCaps(false); view.setMinHeight(dp(48));
        view.setOnClickListener(v -> action.run()); parent.addView(view); return view;
    }
    private ImageButton icon(LinearLayout parent,int drawable,Runnable action) {
        ImageButton view = new ImageButton(this); view.setImageResource(drawable); view.setBackgroundResource(android.R.drawable.list_selector_background); view.setOnClickListener(v -> action.run()); parent.addView(view); return view;
    }
    private void login() {
        generation++; loading = false; token = ""; selected = ""; routeSummary = ""; devices.clear(); positions.clear(); batteries.clear(); route = new JSONArray();
        timer.removeCallbacks(refresh);
        if (account != null) { account.close(); account = null; }
        closeMap();
        root(); ScrollView scroll = new ScrollView(this); root.addView(scroll);
        LinearLayout form = column(); form.setPadding(dp(24),dp(32),dp(24),dp(24)); scroll.addView(form);
        label(form, "Spurtrak", 16);
        button(form,"Сервер: "+BackendClient.BASE_URL,this::serverSettings);
        account = new AccountPanel(this, form, false, value -> { token = value; dashboard(); }, this::login);
    }
    private void dashboard() {
        if (account != null) { account.close(); account = null; }
        root(); FrameLayout canvas = new FrameLayout(this); root.addView(canvas,new LinearLayout.LayoutParams(-1,-1));
        mapFrame = new FrameLayout(this); canvas.addView(mapFrame,new FrameLayout.LayoutParams(-1,-1));
        topOverlay = column(); round(topOverlay); FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(-1,-2,Gravity.TOP); topParams.setMargins(dp(12),dp(12),dp(12),0); canvas.addView(topOverlay,topParams);
        LinearLayout bar = new LinearLayout(this); topOverlay.addView(bar);
        ImageButton menu = icon(bar,R.drawable.ic_menu,this::settings); describe(menu,"Открыть меню настроек");
        TextView title = label(bar,"Мои трекеры",21); title.setLayoutParams(new LinearLayout.LayoutParams(0,dp(56),1)); title.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton profile = icon(bar,R.drawable.ic_profile,this::profile); describe(profile,"Профиль");
        status = label(topOverlay,"Загрузка трекеров…",13); status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bottomOverlay = column(); FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM); bottomParams.setMargins(dp(12),0,dp(12),dp(12)); canvas.addView(bottomOverlay,bottomParams);
        LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.END); actions.setPadding(0,0,0,dp(8)); bottomOverlay.addView(actions);
        routeButton = icon(actions,R.drawable.ic_route,this::period); describe(routeButton,"Маршрут за период"); round(routeButton);
        ImageButton add = icon(actions,R.drawable.ic_add,this::claim); describe(add,"Добавить трекер"); round(add);
        ImageButton reload = icon(actions,R.drawable.ic_refresh,() -> loadDevices(false)); describe(reload,"Обновить положения трекеров"); round(reload);
        LinearLayout card = column(); round(card); bottomOverlay.addView(card);
        select = button(card,"Выбрать трекер ▾",this::chooseDevice); select.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        detail = label(card,"",14);
        routeTools = column(); card.addView(routeTools); routeTools.setVisibility(View.GONE);
        routeTime = label(routeTools,"",14); routeSeek = new SeekBar(this); routeSeek.setMinimumHeight(dp(48)); routeSeek.setContentDescription("Выбрать точку маршрута по времени"); routeTools.addView(routeSeek,new LinearLayout.LayoutParams(-1,dp(48)));
        routeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
            public void onProgressChanged(SeekBar bar,int progress,boolean user) {
                JSONArray point = route.optJSONArray(progress);
                if (point != null) { routeTime.setText("Точка "+(progress+1)+" / "+route.length()+" · "+time(point.optString(2))); if (mapReady && user) { if (googleMap != null) googleMap.point(progress); else map.evaluateJavascript("routePoint("+progress+")",null); } }
            }
        });
        topOverlay.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> mapInsets());
        bottomOverlay.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> { mapInsets(); if(b-t!=ob-ot && route.length()>0)draw(true); });
        openMap(); loadDevices(true); timer.removeCallbacks(refresh); timer.postDelayed(refresh,30000);
    }
    private void round(View view) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable(); background.setColor(Color.WHITE); background.setCornerRadius(dp(20)); view.setBackground(background); view.setElevation(dp(3));
    }
    private void describe(View view,String text) {
        view.setContentDescription(text); view.setTooltipText(text); LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(56),dp(56)); params.setMargins(dp(3),0,dp(3),0); view.setLayoutParams(params);
    }
    private void settings() {
        new AlertDialog.Builder(this).setTitle("Меню").setItems(new String[]{"Настройки приложения", "Настройки трекера", "Полученные SMS", "Команды трекеру", "Удалить трекер"},(dialog,index) -> {
            if(index==0)applicationSettings();
            else if(index==1){if(selected.isEmpty())Toast.makeText(this,"Сначала выберите трекер",Toast.LENGTH_SHORT).show();else startActivity(new Intent(this,MainActivity.class).putExtra("device_id",selected));}
            else if(index==2)sms("","");
            else if(index==3)commands();
            else deleteTracker();
        }).show();
    }
    private void applicationSettings() {
        new AlertDialog.Builder(this).setTitle("Настройки приложения").setItems(new String[]{"Провайдер карты", "Сервер приложения", "О карте и данных"},(dialog,index)->{
            if(index==0)providers();
            else if(index==1)serverSettings();
            else new AlertDialog.Builder(this).setTitle("Карта и данные").setMessage("Для подложки нужен интернет. Отображается последняя полученная точка, её время указано под списком трекеров. Обновление каждые 30 секунд при открытом экране. Разрывы маршрута означают паузы между точками более 30 минут. Линия соединяет GPS-точки и не является построенным автомобильным маршрутом. Параметры самого устройства находятся в разделе «Настройки трекера».").setPositiveButton("Понятно",null).show();
        }).show();
    }
    private void sms(String before,String id) {
        if(selected.isEmpty()){Toast.makeText(this,"Сначала выберите трекер",Toast.LENGTH_SHORT).show();return;}
        String device=selected;
        run(session -> {
            JSONObject page=api.request("GET","/v1/devices/"+encode(device)+"/sms?before="+encode(before)+"&id="+encode(id),session,null);
            JSONArray items=page.getJSONArray("messages");String[] labels=new String[items.length()];
            for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);String text=item.optString("text");labels[i]=item.optString("sender","Неизвестный отправитель")+" · "+item.optString("received_at")+"\n"+text.substring(0,Math.min(text.length(),90));}
            return () -> {AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("SMS трекера");
                if(labels.length==0)dialog.setMessage("Полученных сообщений пока нет.");else dialog.setItems(labels,(d,index)->{JSONObject item=items.optJSONObject(index);String part=item.optInt("total",1)>1?"Часть "+item.optInt("part")+" из "+item.optInt("total")+"\n\n":"";new AlertDialog.Builder(this).setTitle(item.optString("sender","SMS")).setMessage(part+item.optString("text")).setPositiveButton("Закрыть",null).show();});
                if(!page.optString("next_before").isEmpty())dialog.setNeutralButton("Более ранние",(d,w)->sms(page.optString("next_before"),page.optString("next_id")));
                dialog.setNegativeButton("Закрыть",null).show();};
        });
    }
    private void deleteTracker() {
        if(selected.isEmpty())return;String device=selected;
        new AlertDialog.Builder(this).setTitle("Удалить трекер?").setMessage("Будут удалены трекер "+device+", все его координаты, SMS и команды. Сервер перестанет принимать данные с его текущим ключом. Для повторного добавления потребуется подготовить новый ключ устройства. Это действие нельзя отменить.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->run(session->{api.request("DELETE","/v1/devices/"+encode(device),session,null);return ()->{selected="";route=new JSONArray();loadDevices(true);};})).show();
    }
    private void commands() {
        if(selected.isEmpty()){Toast.makeText(this,"Сначала выберите трекер",Toast.LENGTH_SHORT).show();return;}
        String device=selected;
        run(session -> {
            JSONArray items=api.request("GET","/v1/devices/"+encode(device)+"/commands",session,null).optJSONArray("commands");
            StringBuilder history=new StringBuilder("Доставка при следующем подключении трекера.\n");
            if(items!=null)for(int i=items.length()-1;i>=0;i--){JSONObject item=items.getJSONObject(i);String state=item.optString("state");history.append("\n").append(item.optString("text")).append(" — ").append(state.equals("queued")?"ожидает доставки":state.equals("completed")?"выполнена":"ошибка").append("\n").append(item.optString("result")).append("\n");}
            return () -> new AlertDialog.Builder(this).setTitle("Команды трекеру").setMessage(history.toString()).setPositiveButton("Новая команда",(d,w)->chooseCommand(device)).setNeutralButton("Обновить",(d,w)->commands()).setNegativeButton("Закрыть",null).show();
        });
    }
    private String batteryLabel(JSONObject point) {
        if(point==null)return "";
        JSONObject data=point.optJSONObject("data");
        if(data==null || !data.has("battery_percent"))return "";
        int percent=data.optInt("battery_percent",-1);
        if(percent<0)return "\nАккумулятор: нет измерения";
        return String.format(Locale.getDefault(),"\nАккумулятор: ≈%d%% · %.2f В · цикл %d мин.",percent,data.optInt("battery_mv")/1000.0,data.optInt("cycle_seconds")/60)+" · "+time(point.optString("recorded_at"));
    }
    private void chooseCommand(String device) {
        String[] commands={"STATUS","LOC","GET CONFIG","GET NETWORK"};
        new AlertDialog.Builder(this).setTitle("Отправить команду").setItems(new String[]{"Состояние","Последние координаты","Настройки трекера","Сетевые настройки"},(d,index)->enqueueCommand(device,commands[index])).show();
    }

    private void enqueueCommand(String device,String text) {
        run(session -> {api.request("POST","/v1/devices/"+encode(device)+"/commands",session,new JSONObject().put("text",text));return () -> {Toast.makeText(this,"Команда в очереди. Результат появится после связи с трекером.",Toast.LENGTH_LONG).show();commands();};});
    }
    private void serverSettings() {
        LinearLayout form=column();EditText url=field(form,"Адрес сервера приложения",false);url.setText(BackendClient.BASE_URL);
        label(form,"Сеансы входа хранятся отдельно для каждого сервера. Для другого сервера может потребоваться вход и подготовка устройства. Уже добавленные трекеры меняют адрес отдельно через Bluetooth.",14);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Сервер приложения").setView(scroll(form)).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(v->dialog.getButton(-1).setOnClickListener(b->{try {
            String normalized=BackendClient.normalizeServer(url.getText().toString());
            if(!normalized.equals(BackendClient.BASE_URL) || !getSharedPreferences("service",MODE_PRIVATE).contains("url")) {
                getSharedPreferences("service",MODE_PRIVATE).edit().putString("url",normalized).commit();
                BackendClient.BASE_URL=normalized;dialog.dismiss();recreate();
            }else dialog.dismiss();
        }catch(IllegalArgumentException e){url.setError(e.getMessage());}}));dialog.show();
    }
    private boolean googleConfigured() {
        try { Bundle metadata = getPackageManager().getApplicationInfo(getPackageName(),android.content.pm.PackageManager.GET_META_DATA).metaData; return metadata!=null && !metadata.getString("com.google.android.geo.API_KEY","").isBlank(); }
        catch(android.content.pm.PackageManager.NameNotFoundException error) { return false; }
    }
    private void providers() {
        boolean google = getSharedPreferences("map_settings",MODE_PRIVATE).getBoolean("google",false);
        new AlertDialog.Builder(this).setTitle("Провайдер карты").setSingleChoiceItems(new String[]{"OpenStreetMap", "Google Maps"},google?1:0,(dialog,index) -> {
            if(index==1 && !googleConfigured()) {
                dialog.dismiss(); new AlertDialog.Builder(this).setTitle("Google Maps пока недоступна").setMessage("Google Maps ещё не подключена к этому приложению. Пока используйте OpenStreetMap — трекеры и маршруты доступны на ней.").setPositiveButton("Понятно",null).show(); return;
            }
            if(index==1 && com.google.android.gms.common.GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)!=com.google.android.gms.common.ConnectionResult.SUCCESS) {
                dialog.dismiss(); new AlertDialog.Builder(this).setMessage("Для Google Maps нужны актуальные сервисы Google Play. OpenStreetMap продолжает работать.").setPositiveButton("Понятно",null).show(); return;
            }
            getSharedPreferences("map_settings",MODE_PRIVATE).edit().putBoolean("google",index==1).apply(); dialog.dismiss(); openMap();
        }).setNegativeButton("Закрыть",null).show();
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
        int top=topOverlay.getHeight()+dp(24),bottom=bottomOverlay.getHeight()+dp(24);
        if(googleMap!=null)googleMap.padding(top,bottom);
        else if(map!=null)map.evaluateJavascript("setInsets("+(top/getResources().getDisplayMetrics().density)+","+(bottom/getResources().getDisplayMetrics().density)+")",null);
    }
    @SuppressLint("SetJavaScriptEnabled")
    private void configureMap() {
        mapReady = false;
        WebSettings settings = map.getSettings(); settings.setJavaScriptEnabled(true); settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString(settings.getUserAgentString()+" SpurtrakAndroid/0.6 (+https://tracker.pmat.pp.ua)");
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
        if (googleMap!=null) { googleMap.render(markers,selected,route,fit); return; }
        map.evaluateJavascript("render("+markers+","+JSONObject.quote(selected)+","+route+","+fit+")",null);
    }
    private String name(JSONObject device) { return device.optString("name", "").isBlank() ? device.optString("id") : device.optString("name"); }
    private interface Work { Runnable execute(String session) throws Exception; }
    private void run(Work work) {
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
                        new KeyStore(this,"spurtrak-account-v1","account_session").remove(BackendClient.BASE_URL); login();
                        Toast.makeText(this,"Сеанс истёк. Войдите снова.",Toast.LENGTH_LONG).show();
                    } else status.setText(error instanceof BackendClient.Failure failure && failure.code.equals("claim_unavailable")
                        ? "Проверьте код: трекер не найден или уже принадлежит аккаунту."
                        : "Не удалось загрузить данные. Проверьте интернет и нажмите ↻.");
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
                if (devices.stream().noneMatch(d -> d.optString("id").equals(selected))) { selected = devices.isEmpty() ? "" : devices.get(0).optString("id"); route = new JSONArray(); }
                status.setText(devices.isEmpty() ? "Пока нет трекеров. Добавьте первый по Bluetooth." : "Трекеров: "+devices.size()+" · с координатами: "+positions.size()+" · обновлено "+DateTimeFormatter.ofPattern("HH:mm").format(LocalTime.now()));
                selection(); if (!routeSummary.isEmpty()) status.setText(routeSummary); draw(fit);
            };
        });
    }
    private void selection() {
        routeTools.setVisibility(route.length()>0 ? View.VISIBLE : View.GONE);
        routeButton.setEnabled(!selected.isEmpty()); select.setEnabled(!devices.isEmpty());
        JSONObject device = devices.stream().filter(d -> d.optString("id").equals(selected)).findFirst().orElse(null);
        select.setText(device == null ? "Нет трекеров" : name(device)+" ▾");
        JSONObject point = positions.get(selected);
        detail.setText((!routeSummary.isEmpty() ? routePeriod : point == null ? "Нет координат: ожидаем первую отправку с трекера." : "Последняя точка: "+time(point.optString("recorded_at")))+batteryLabel(batteries.get(selected)));
        if(device!=null && !device.optString("sim_phone").isEmpty() && routeSummary.isEmpty())detail.append("\nSIM трекера: "+device.optString("sim_phone"));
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
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Выберите трекер").setView(layout).setNegativeButton("Закрыть",null).create();
        list.setOnItemClickListener((parent,view,index,id) -> { selected = visible.get(index).optString("id"); route = new JSONArray(); routeSummary = ""; status.setText("Выберите трекер или период маршрута"); selection(); draw(false); if (mapReady) { if(googleMap!=null)googleMap.focus(selected); else map.evaluateJavascript("focusDevice("+JSONObject.quote(selected)+")",null); } dialog.dismiss(); }); dialog.show();
    }
    private EditText field(LinearLayout parent,String text,boolean secret) {
        TextView caption = label(parent,text,14); EditText view = new EditText(this); view.setId(View.generateViewId()); caption.setLabelFor(view.getId()); view.setSingleLine(true); view.setSaveEnabled(false); view.setMinHeight(dp(48));
        view.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0)); parent.addView(view); return view;
    }
    private ScrollView scroll(View content) { ScrollView scroll = new ScrollView(this); scroll.addView(content); return scroll; }
    private void claim() { startActivityForResult(new Intent(this,AddDeviceActivity.class),42); }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==42 && result==RESULT_OK && data!=null) {selected=data.getStringExtra("device_id");loadDevices(true);}
    }
    private void period() {
        LinearLayout form = column();
        label(form,"Период · "+ZoneId.systemDefault()+"\nДо 31 дня. Конец периода не включается.",14);
        Button start = button(form,"С: "+time(from.toString()),() -> { }); Button end = button(form,"До: "+time(to.toString()),() -> { });
        start.setOnClickListener(v -> pickTime(from,value -> { from=value; start.setText("С: "+time(from.toString())); }));
        end.setOnClickListener(v -> pickTime(to,value -> { to=value; end.setText("До: "+time(to.toString())); }));
        button(form,"Последние 24 часа",() -> { to=Instant.now(); from=to.minus(Duration.ofDays(1)); start.setText("С: "+time(from.toString())); end.setText("До: "+time(to.toString())); });
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Маршрут выбранного трекера").setView(scroll(form)).setNegativeButton("Закрыть",null).setNeutralButton("Очистить",(d,w) -> { route = new JSONArray(); routeSummary = ""; status.setText("Выберите трекер или период маршрута"); selection(); draw(false); }).setPositiveButton("Показать",null).create();
        dialog.setOnShowListener(v -> dialog.getButton(-1).setOnClickListener(button -> {
            if (!to.isAfter(from) || Duration.between(from,to).compareTo(Duration.ofDays(31))>0) { Toast.makeText(this,"Выберите период от начала до конца, не более 31 дня",Toast.LENGTH_LONG).show(); return; }
            if (loading) { Toast.makeText(this,"Дождитесь загрузки данных",Toast.LENGTH_SHORT).show(); return; }
            dialog.dismiss(); loadRoute();
        })); dialog.show();
    }
    private void pickTime(Instant initial,java.util.function.Consumer<Instant> result) {
        ZonedDateTime date = initial.atZone(ZoneId.systemDefault());
        new DatePickerDialog(this,(view,y,m,d) -> new TimePickerDialog(this,(clock,h,min) -> result.accept(LocalDateTime.of(y,m+1,d,h,min).atZone(ZoneId.systemDefault()).toInstant()),date.getHour(),date.getMinute(),true).show(),date.getYear(),date.getMonthValue()-1,date.getDayOfMonth()).show();
    }
    private void loadRoute() {
        String device = selected; Instant rangeStart = from, rangeEnd = to;
        status.setText("Загрузка маршрута…"); routeSummary = ""; route = new JSONArray(); draw(false);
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
                if (points.length()>0) routeTime.setText("Точка 1 / "+points.length()+" · "+time(points.optJSONArray(0).optString(2)));
                draw(true);
                routeSummary = points.length()==0 ? "За выбранный период точек нет." : "Маршрут: "+points.length()+" точек"+(truncated ? " · показаны первые 10 000, сократите период" : "");
                status.setText(routeSummary);
                routePeriod = time(rangeStart.toString())+" — "+time(rangeEnd.toString()); detail.setText(routePeriod);
            };
        });
    }
    private void profile() {
        timer.removeCallbacks(refresh);
        ScrollView scroll = new ScrollView(this); LinearLayout form = column(); form.setPadding(dp(16),0,dp(16),dp(16)); scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("Закрыть",null).create();
        AccountPanel panel = new AccountPanel(this,form,true,value -> { if (!token.equals(value)) { token=value; generation++; loading=false; } },() -> { dialog.dismiss(); login(); });
        profilePanel = panel; dialog.setOnDismissListener(d -> { panel.close(); profilePanel = null; if (!token.isEmpty() && resumed) timer.postDelayed(refresh,30000); }); dialog.show();
    }
    @Override public void onBackPressed() { if (account!=null && account.back())return; super.onBackPressed(); }
    @Override protected void onStart() { super.onStart(); started=true; if(googleMap!=null)googleMap.start(); }
    @Override protected void onStop() { if(googleMap!=null)googleMap.stop(); started=false; super.onStop(); }
    @Override public void onLowMemory() { super.onLowMemory(); if(googleMap!=null)googleMap.lowMemory(); }
    @Override protected void onResume() { super.onResume(); resumed=true; if (!token.isEmpty()) { if (!hasSession(this)) login(); else { timer.removeCallbacks(refresh); timer.postDelayed(refresh,30000); } } if(map!=null)map.onResume(); if(googleMap!=null)googleMap.resume(); }
    @Override protected void onPause() { if(googleMap!=null)googleMap.pause(); resumed=false; timer.removeCallbacks(refresh); if(map!=null)map.onPause(); super.onPause(); }
    @Override protected void onDestroy() { closed=true; generation++; timer.removeCallbacks(refresh); if(account!=null)account.close(); if(profilePanel!=null)profilePanel.close(); closeMap(); worker.shutdownNow(); super.onDestroy(); }
}
