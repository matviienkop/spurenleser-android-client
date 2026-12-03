package pl.pasha.spurtrak;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.BluetoothDevice;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import java.time.Instant;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class MainActivity extends Activity implements BleClient.Listener {
    private final BackendClient remoteApi=new BackendClient();
    private final String remoteOrigin=BackendClient.BASE_URL;
    private final ExecutorService remoteWorker=Executors.newSingleThreadExecutor();
    private String remoteDevice="",remoteSession="",remoteLast="",remotePending="",remoteReceived="",remoteFailure="";
    private boolean remoteBusy,remoteWaiting,remoteWriting,remoteApply;
    private String remoteDeferred;
    private volatile boolean remoteClosed;
    private Runnable remoteDrafts;
    private final Runnable remotePoll=new Runnable(){@Override public void run(){if(resumed && remoteAvailable() && (remoteWaiting || remoteApply || !remotePending.isEmpty()))remoteSync(null);if(resumed)timer.postDelayed(this,5000);}};
    private boolean remoteAvailable(){return !remoteDevice.isEmpty() && !remoteSession.isEmpty() && (ble==null || !ble.ready());}
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private record Job(String command, Consumer<String> callback) { }
    private BleClient ble;
    private LinearLayout content, devices, mapPage, settingsPage, connectionPage;
    private final List<LinearLayout> sections=new ArrayList<>();
    private final List<Button> sectionHeaders=new ArrayList<>();
    private final List<Button> navigation=new ArrayList<>();
    private ScrollView pageScroll;
    private Button connectShortcut;
    private TextView connection, feedback, location, catalogNote, confirmed, pinState, keyHelp, apnPasswordState;
    private Button unlock, disconnectButton, refreshLocationButton, readSettingsButton;
    private Switch renewKey;
    private final List<View> settingControls = new ArrayList<>();
    private final EditText[] trustedPhones = new EditText[4];
    private boolean settingsLoaded, hasSnapshot;
    private final Map<String,String> savedSettings = new HashMap<>();
    private String configReply, networkReply, phonesReply, profileAddress = "";
    private SharedPreferences cache;
    private String savedOwner = "";
    private EditText owner, pin, accessKey, apn, apnUser, apnPass, server;
    private Spinner provider, recordInterval, sendInterval;
    private Switch bluetooth, roaming;
    private WebView map;
    private KeyStore keyStore;
    private byte[] key;
    private String nonce, salt;
    private boolean setup, busy, refreshing, resumed, authenticated;
    private long sequence;
    private ProviderCatalog.Profile selected = ProviderCatalog.POLAND[0];
    private double lastLat = Double.NaN, lastLon = Double.NaN;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (resumed && ble != null && ble.ready() && (setup || authenticated) && !busy && jobs.isEmpty()) send("LOC", MainActivity.this::showLocation);
            if (resumed) timer.postDelayed(this, 10000);
        }
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!DashboardActivity.hasSession(this)) { finish(); return; }
        keyStore = new KeyStore(this);
        cache = getSharedPreferences("settings_cache", MODE_PRIVATE);
        String requested=getIntent().getStringExtra("device_id");
        if(requested!=null && requested.matches("[0-9a-f]{12}"))try {
            JSONObject session=new JSONObject(new KeyStore(this,"spurtrak-account-v1","account_session").load(remoteOrigin));
            remoteDevice=requested;remoteSession=session.getString("access_token");
            String scope=remoteOrigin+":"+session.getString("user_id")+":"+remoteDevice;
            cache=getSharedPreferences("remote_settings_"+Protocol.hex(java.security.MessageDigest.getInstance("SHA-256").digest(scope.getBytes(java.nio.charset.StandardCharsets.UTF_8))),MODE_PRIVATE);
            remoteFailure=cache.getString("failure","");remotePending=cache.getString("pending","");remoteReceived=cache.getString("received","");remoteLast=cache.getString("snapshot_id","");
        }catch(Exception error){finish();return;}

        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245,248,247));setContentView(root);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
        });
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),dp(8),dp(20),dp(8));root.addView(content);
        button("‹ К карте трекеров", this::finish);
        title("Настройки трекера");
        connection=label("Нет подключения");
        feedback=label("");feedback.setVisibility(View.GONE);
        pageScroll=new ScrollView(this);root.addView(pageScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout pages=new LinearLayout(this);pages.setOrientation(LinearLayout.VERTICAL);pageScroll.addView(pages);
        mapPage=page(pages);settingsPage=page(pages);connectionPage=page(pages);
        LinearLayout tabs=new LinearLayout(this);root.addView(tabs);
        String[] names={"Карта","Настройки","Подключение"};
        for(int i=0;i<names.length;i++) {
            final int index=i;Button tab=new Button(this);tab.setText(names[i]);tab.setTextSize(13);tab.setAllCaps(false);
            tabs.addView(tab,new LinearLayout.LayoutParams(0,dp(56),1));navigation.add(tab);tab.setOnClickListener(v->showPage(index));
        }
        content=connectionPage;
        title("Подключение к трекеру");
        label("Для подключения по Bluetooth трекер должен быть рядом и включён.");
        button("Найти по Bluetooth", this::scan);
        devices=new LinearLayout(this);devices.setOrientation(LinearLayout.VERTICAL);content.addView(devices);
        disconnectButton=button("Отключиться",()->ble.disconnect());
        content=mapPage;
        title("Где мой трекер");
        location = label("Положение пока неизвестно. Подключите трекер, чтобы получить координаты.");
        connectShortcut=button("Подключить трекер",()->showPage(2));
        refreshLocationButton = button("Обновить положение", () -> send("LOC", this::showLocation));
        map = new WebView(this); content.addView(map, new LinearLayout.LayoutParams(-1, dp(330)));
        configureMap();map.setVisibility(View.GONE);
        label("Карта © OpenStreetMap. Для загрузки карты нужен интернет; координаты передаются сервису карты.");
        content=settingsPage;
        title("Настройки");
        confirmed = label("Подключите трекер, чтобы загрузить его настройки.");confirmed.setMinLines(2);confirmed.setMaxLines(2);
        readSettingsButton = button("Обновить с трекера", this::refresh);
        section("Доступ", "Владелец, PIN и доверенные номера");
        owner = field("Телефон владельца", InputType.TYPE_CLASS_PHONE);
        pin = field("Новый PIN (6–8 цифр)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pinState = label("Состояние PIN ещё не прочитано");
        label("Доверенные номера могут читать состояние. Пустое поле удаляет номер из списка.");
        for (int i=0;i<trustedPhones.length;i++) trustedPhones[i]=field("Доверенный номер " + (i+1), InputType.TYPE_CLASS_PHONE);
        renewKey=toggle("Обновить ключ приложения при сохранении");
        settingsButton("Сохранить", this::saveAccess);
        content=connectionPage;
        accessKey = field("Ключ доступа из SMS", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        unlock = button("Подтвердить доступ", () -> { String secret = accessKey.getText().toString().trim(); accessKey.setText(""); handshake(secret); });
        keyHelp = label("Для этого трекера нужен ключ доступа. Отправьте GET BLEKEY с телефона владельца на номер трекера и вставьте ключ из ответа.");
        section("Запись маршрута", "Как часто сохранять и отправлять точки");
        recordInterval = intervals("Сохранять положение каждые…");
        sendInterval = intervals("Отправлять накопленные данные каждые…");
        label("Точки накапливаются без сети и отправляются после восстановления связи.");
        settingsButton("Сохранить", () -> save("SET RECORD_INTERVAL " + interval(recordInterval) + " SEND_INTERVAL " + interval(sendInterval)));

        section("Связь и интернет", "Bluetooth, SIM-карта и роуминг");
        bluetooth = toggle("Bluetooth включён");
        roaming = toggle("Мобильные данные в роуминге");
        label("Оператор · Польша");
        provider = new Spinner(this); provider.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ProviderCatalog.POLAND)); content.addView(provider);
        catalogNote = label("Выберите оператора — настройки интернета заполнятся автоматически.");
        LinearLayout connectionSection=content;
        LinearLayout advanced=new LinearLayout(this);advanced.setOrientation(LinearLayout.VERTICAL);
        button("Показать ручные настройки",()->advanced.setVisibility(advanced.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        content.addView(advanced);advanced.setVisibility(View.GONE);content=advanced;
        apn = field("Точка доступа (APN)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        apnUser = field("Имя пользователя", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        apnPass = field("Новый пароль интернета", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apnPasswordState = label("Состояние пароля APN ещё не прочитано");
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                selected = ProviderCatalog.POLAND[position];
                catalogNote.setText(position==0?"Указаны настройки трекера. Можно выбрать оператора из списка.":"Настройки выбранного оператора заполнены. Нажмите «Сохранить», чтобы применить.");
                if (position != 0) { apn.setText(selected.apn()); apnUser.setText(selected.username()); apnPass.setText(selected.password()); }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        button("Источник настроек оператора", () -> { if (!selected.source().isEmpty()) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(selected.source()))); });
        server = field("Адрес сервера трекера", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        label("HTTPS-адрес, на который плата отправляет данные и заходит за командами. Адрес сервера приложения меняется отдельно. После смены сервера может потребоваться подготовка устройства на нём.");
        content=connectionSection;
        settingsButton("Сохранить", this::saveConnection);
        settingControls.addAll(Arrays.asList(owner, pin, recordInterval, sendInterval, bluetooth, roaming, provider, apn, apnUser, apnPass, server));
        settingControls.addAll(Arrays.asList(trustedPhones));
        ble = new BleClient(this,this);
        restoreSnapshot();
        updateAccessUi();showPage(1);
        if(remoteAvailable())remoteSync("GET SETTINGS");
    }
    private LinearLayout page(LinearLayout parent) {
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(20),dp(8),dp(20),dp(24));parent.addView(page);return page;
    }
    private void showPage(int index) {
        mapPage.setVisibility(index==0?View.VISIBLE:View.GONE);settingsPage.setVisibility(index==1?View.VISIBLE:View.GONE);connectionPage.setVisibility(index==2?View.VISIBLE:View.GONE);
        for(int i=0;i<navigation.size();i++) {navigation.get(i).setTextColor(i==index?Color.WHITE:Color.rgb(21,66,61));navigation.get(i).setBackgroundTintList(android.content.res.ColorStateList.valueOf(i==index?Color.rgb(21,105,95):Color.rgb(232,239,237)));}
        pageScroll.scrollTo(0,0);
    }
    private void section(String name,String description) {
        content=settingsPage;
        int index=sections.size();
        Button header=button(name+"  ▾",()->{
            boolean open=sections.get(index).getVisibility()!=View.VISIBLE;
            for(int i=0;i<sections.size();i++) {sections.get(i).setVisibility(open && i==index?View.VISIBLE:View.GONE);sectionHeaders.get(i).setText(sectionHeaders.get(i).getTag()+ (open && i==index?"  ▴":"  ▾"));}
        });
        header.setTag(name);sectionHeaders.add(header);
        LinearLayout section=new LinearLayout(this);section.setOrientation(LinearLayout.VERTICAL);section.setPadding(dp(12),dp(8),dp(12),dp(16));section.setBackgroundColor(Color.WHITE);
        settingsPage.addView(section);sections.add(section);section.setVisibility(View.GONE);content=section;label(description);
    }
    private int dp(int value) { return (int)(value*getResources().getDisplayMetrics().density); }
    private void title(String value) { TextView view=label(value);view.setTextSize(23);view.setTextColor(Color.rgb(21,66,61));view.setPadding(0,dp(8),0,dp(12)); }
    private TextView label(String value) { TextView view=new TextView(this);view.setText(value);view.setTextSize(15);view.setPadding(0,dp(5),0,dp(5));content.addView(view);return view; }
    private EditText field(String hint,int type) { TextView caption=label(hint);EditText view=new EditText(this);view.setHint("");view.setTag(caption);view.setInputType(type);view.setSingleLine(true);view.setSaveEnabled(false);content.addView(view);return view; }
    private Button button(String text,Runnable action) { Button view=new Button(this);view.setText(text);view.setAllCaps(false);view.setOnClickListener(v->action.run());content.addView(view);return view; }
    private Button settingsButton(String text,Runnable action) {
        Button view=button(text,()->{if((!remoteAvailable() || (!remoteWriting && remoteDeferred==null)) && (settingsLoaded || (!ble.ready() && hasSnapshot))) action.run();else state("Сначала прочитайте настройки устройства");});
        settingControls.add(view);return view;
    }
    private void updateAccessUi() {
        boolean connected=ble!=null && ble.ready() && nonce!=null;
        disconnectButton.setVisibility(ble.ready()?View.VISIBLE:View.GONE);
        connectShortcut.setVisibility(connected && (setup || authenticated)?View.GONE:View.VISIBLE);
        connection.setText(!ble.ready()?(remoteAvailable()?"Через сервер · "+remoteDevice:"Нет подключения"):authenticated?"Трекер подключён":setup?"Трекер подключён · нужна первая настройка":"Подтверждение доступа…");
        boolean canRequest=connected && (setup || authenticated);
        refreshLocationButton.setEnabled(canRequest);
        readSettingsButton.setEnabled(canRequest || (remoteAvailable() && !remoteBusy && !remoteWaiting));
        boolean allowed=(connected && (setup || authenticated) && settingsLoaded) || (!ble.ready() && hasSnapshot);
        for(View view:settingControls) view.setEnabled(allowed && (!remoteAvailable() || (!remoteWriting && remoteDeferred==null)));
        renewKey.setEnabled(connected && authenticated && settingsLoaded);
        if(!connected)renewKey.setChecked(false);
        boolean needsKey=connected && !setup && !authenticated;
        accessKey.setVisibility(needsKey?View.VISIBLE:View.GONE);
        ((View)accessKey.getTag()).setVisibility(needsKey?View.VISIBLE:View.GONE);
        unlock.setVisibility(needsKey?View.VISIBLE:View.GONE);
        keyHelp.setVisibility(needsKey?View.VISIBLE:View.GONE);
    }
    private void save(String command) {
        String changes=Protocol.changedSettings(command,savedSettings);
        if(changes.isEmpty()) {state("Нет изменённых параметров");return;}
        if(!ble.ready()) {if(remoteAvailable()){remoteDrafts=preserveOtherSections(changes);remoteSync(changes);}else offerSms(changes);return;}
        Runnable keepDrafts=preserveOtherSections(changes);
        send(changes,response->{if(response.startsWith("OK")) {if(changes.contains(" APN_PASS "))apnPass.setText("");if(changes.contains(" PIN "))pin.setText("");refresh(keepDrafts);}});
    }
    private void saveAccess() {
        try {
            String number=Protocol.phone(owner.getText().toString()),code=pin.getText().toString();
            StringBuilder command=new StringBuilder("SET OWNER ").append(number);
            if(!code.isEmpty() || setup) {requirePin(code);command.append(" PIN ").append(code);}
            for(int i=0;i<trustedPhones.length;i++) {
                String value=trustedPhones[i].getText().toString().trim();
                command.append(" PHONE").append(i+2).append(' ').append(value.isEmpty()?"-":Protocol.phone(value));
            }
            Runnable submit=()->{
                if(setup || renewKey.isChecked()) {
                    if(!ble.ready()) {state("Для обновления ключа подключитесь по Bluetooth");return;}
                    byte[] random=new byte[32];new java.security.SecureRandom().nextBytes(random);
                    String secret=Protocol.hex(random);Arrays.fill(random,(byte)0);
                    if(setup) {try {keyStore.save(ble.deviceAddress(),secret);} catch(Exception e) {state("Не удалось сохранить ключ: "+e.getMessage());return;}}
                    String changes=Protocol.changedSettings(command.toString(),savedSettings)+" BLE_KEY "+secret;
                    if(changes.startsWith(" BLE_KEY")) changes="SET"+changes;
                    send(changes,reply->{if(reply.startsWith("OK")){pin.setText("");renewKey.setChecked(false);handshake(secret);}});
                } else save(command.toString());
            };
            if((!savedOwner.isEmpty() && !number.equals(savedOwner)) || renewKey.isChecked()) {
                new AlertDialog.Builder(this).setTitle("Изменить доступ?")
                    .setMessage("При смене владельца прежний номер потеряет права владельца. При обновлении ключа другие приложения потребуется подключить заново.")
                    .setPositiveButton("Сохранить",(dialog,which)->submit.run()).setNegativeButton("Отмена",null).show();
            } else submit.run();
        } catch(Exception e) {state(e.getMessage());}
    }
    private void saveConnection() {
        try {
            StringBuilder command=new StringBuilder("SET BT ").append(bluetooth.isChecked()?"ON":"OFF")
                .append(" ROAMING ").append(roaming.isChecked()?"ON":"OFF");
            String a=apn.getText().toString().trim(),url=server.getText().toString().trim();
            if(!a.equals(emptyDash(savedSettings.get("APN")))) command.append(" APN ").append(token(a,63));
            command.append(" APN_USER ").append(tokenOrDash(apnUser.getText().toString(),31));
            String password=apnPass.getText().toString();
            if(!password.isEmpty() || provider.getSelectedItemPosition()!=0) command.append(" APN_PASS ").append(tokenOrDash(password,31));
            if(!url.equals(emptyDash(savedSettings.get("SERVER")))) {
                String value=token(url,127);if(!value.startsWith("https://"))throw new IllegalArgumentException("Нужен HTTPS-адрес");
                command.append(" SERVER ").append(value);
            }
            if(!bluetooth.isChecked() && "ON".equals(savedSettings.get("BT"))) {
                new AlertDialog.Builder(this).setTitle("Сохранить и выключить Bluetooth?")
                    .setMessage("Соединение прервётся. Включить Bluetooth обратно можно через сервер или по SMS: SET BT ON.")
                    .setPositiveButton("Сохранить",(dialog,which)->save(command.toString())).setNegativeButton("Отмена",null).show();
            } else save(command.toString());
        } catch(Exception e) {state(e.getMessage());}
    }
    private Switch toggle(String text) { Switch view=new Switch(this);view.setText(text);view.setPadding(0,dp(10),0,dp(10));content.addView(view);return view; }
    private Spinner intervals(String title) {
        label(title);Spinner spinner=new Spinner(this);
        List<String> options=new ArrayList<>();List<Integer> values=new ArrayList<>();
        for(int seconds:ProviderCatalog.INTERVALS) {values.add(seconds);options.add(seconds<60?seconds+" сек.":(seconds/60)+" мин.");}
        spinner.setTag(values);
        spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options));content.addView(spinner);return spinner;
    }
    @SuppressWarnings("unchecked")
    private int interval(Spinner spinner) { return ((List<Integer>)spinner.getTag()).get(spinner.getSelectedItemPosition()); }
    @SuppressWarnings("unchecked")
    private void setInterval(Spinner spinner,String raw) {
        int value=Integer.parseInt(raw);List<Integer> values=(List<Integer>)spinner.getTag();
        if(!values.contains(value)) {
            values.add(value);
            ArrayAdapter<String> adapter=(ArrayAdapter<String>)spinner.getAdapter();
            adapter.add(value+" секунд · своё значение");adapter.notifyDataSetChanged();
        }
        spinner.setSelection(values.indexOf(value));
    }
    private static String token(String text,int max) {
        String value=text.trim();if(value.isEmpty() || value.length()>max || !value.matches("[!-~]+")) throw new IllegalArgumentException("Проверьте поле: только латиница без пробелов, до "+max+" символов");return value;
    }
    private static String tokenOrDash(String text,int max) { return text.trim().isEmpty()?"-":token(text,max); }
    private static void requirePin(String code) { if(!code.matches("[0-9]{6,8}")) throw new IllegalArgumentException("PIN должен содержать 6–8 цифр"); }
    private void scan() {
        String[] permissions=Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        for(String permission:permissions) if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED) {requestPermissions(permissions,10);return;}
        devices.removeAllViews();ble.scan();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {super.onRequestPermissionsResult(code,permissions,grants);if(code==10) {for(int grant:grants) if(grant!=PackageManager.PERMISSION_GRANTED){state("Для Bluetooth нужен доступ к ближайшим устройствам; на старом Android — к геопозиции.");return;}scan();}}
    @Override public void state(String value) {
        if(value==null || value.equals("Настройки прочитаны")) {feedback.setVisibility(View.GONE);return;}
        if(value.startsWith("ERR ")) value="Трекер не выполнил запрос. Проверьте подключение и повторите.";
        if(value.startsWith("BLE отключён")) value="Связь с трекером прервана";
        feedback.setText(value);feedback.setVisibility(View.VISIBLE);
    }
    @Override public void found(BluetoothDevice device,String name) {
        Button button=new Button(this);button.setText(name);button.setAllCaps(false);devices.addView(button);button.setOnClickListener(v->ble.connect(device));
    }
    @Override public void connected() {lastLat=Double.NaN;lastLon=Double.NaN;map.loadUrl("about:blank");map.setVisibility(View.GONE);location.setText("Получаем положение трекера…");connection.setText("Подключено по Bluetooth");settingsLoaded=false;hasSnapshot=false;savedSettings.clear();profileAddress=ble.deviceAddress();owner.setText("");for(EditText field:trustedPhones) field.setText("");confirmed.setText("Загрузка настроек…");handshake(keyStore.load(ble.deviceAddress()));}
    @Override public void disconnected() {clearKey();nonce=null;salt=null;setup=false;authenticated=false;jobs.clear();busy=false;settingsLoaded=false;updateAccessUi();confirmed.setText(remoteAvailable()?"Сохранённые настройки · ожидают обновления с платы" : "Нет подключения. Показаны последние настройки. Изменения можно отправить по SMS.");if(remoteAvailable())remoteSync("GET SETTINGS"); if (!Double.isNaN(lastLat)) location.append("\nСвязь прервана. На карте последняя полученная позиция.");}
    private void clearKey() {if(key!=null) Arrays.fill(key,(byte)0);key=null;authenticated=false;}
    private void handshake(String code) {
        if(busy) {state("Дождитесь завершения команды");return;}
        clearKey();jobs.clear();settingsLoaded=false;updateAccessUi();
        ble.request("CHALLENGE",response->{
            try {
                if(!response.startsWith("HELLO ")) throw new IllegalStateException(response);
                Map<String,String> values=Protocol.fields(response);nonce=values.get("nonce");salt=values.get("salt");setup="1".equals(values.get("setup"));sequence=0;updateAccessUi();
                if(nonce==null || salt==null || nonce.length()!=32 || salt.length()!=32) throw new IllegalStateException("Некорректное приветствие");
                if(setup) {if(!remoteDevice.isEmpty()){state("Это неподготовленный трекер. Используйте добавление устройства.");ble.disconnect();return;}state("Первичная настройка открыта. Задайте владельца и PIN.");refresh();}
                else if(code!=null) {
                    if (!code.matches("[0-9a-fA-F]{64}")) throw new IllegalArgumentException("Вставьте ключ из ответа трекера целиком (64 символа)");
                    key=Protocol.unhex(code);
                    send("STATUS",reply->{if(reply.startsWith("OK")){authenticated=true;try { keyStore.save(ble.deviceAddress(),code); } catch(Exception e) { state("Доступ подтверждён, но ключ не сохранён: "+e.getMessage()); } if(!remoteDevice.isEmpty())send("IDENTIFY",identity->{if(remoteDevice.equals(Protocol.fields(identity).get("id")))refresh();else{state("Это другой трекер. Выберите устройство, открытое на карте.");ble.disconnect();}});else refresh();}});
                } else state("Введите ключ доступа из SMS");
            } catch(Exception e) {clearKey();updateAccessUi();state(e.getMessage());}
        });
    }
    private void send(String command,Consumer<String> callback) {jobs.add(new Job(command,callback));next();}
    private void next() {
        if(busy || jobs.isEmpty()) return;
        Job job=jobs.removeFirst();
        if(!ble.ready() || nonce==null || (!setup && key==null)) {jobs.clear();state("Откройте «Подключение» и подключите трекер");return;}
        busy=true;
        try {
            boolean secured=!setup;long seq=secured?++sequence:0;
            byte[] requestKey=key==null?null:key.clone();String requestNonce=nonce;
            String wire=secured?Protocol.request(requestKey,requestNonce,seq,job.command()):job.command();
            ble.request(wire,raw->{
                busy=false;
                try {
                    String response=secured?Protocol.verify(requestKey,requestNonce,seq,raw):raw;
                    if(!response.startsWith("OK")) {jobs.clear();state(response);job.callback().accept(response);return;}
                    if(response.startsWith("OK SAVED")) state("Устройство сохранило изменение");
                    job.callback().accept(response);next();
                } catch(Exception e) {jobs.clear();clearKey();settingsLoaded=false;updateAccessUi();state(e.getMessage());}
                finally {if(requestKey!=null) Arrays.fill(requestKey,(byte)0);}
            });
        } catch(Exception e) {busy=false;jobs.clear();state(e.getMessage());}
    }
    private Runnable preserveOtherSections(String command) {
        List<Runnable> restore=new ArrayList<>();
        if(!command.matches(".* (OWNER|PIN|PHONE[2-5]) .*")) {
            for(EditText field:trustedPhones) {String text=field.getText().toString();restore.add(()->field.setText(text));}
            String number=owner.getText().toString(),code=pin.getText().toString();
            restore.add(()->{owner.setText(number);pin.setText(code);});
        }
        if(!command.contains(" RECORD_INTERVAL ") && !command.contains(" SEND_INTERVAL ")) {
            int record=interval(recordInterval),send=interval(sendInterval);
            restore.add(()->{setInterval(recordInterval,Integer.toString(record));setInterval(sendInterval,Integer.toString(send));});
        }
        if(!command.matches(".* (BT|ROAMING|APN|APN_USER|APN_PASS|SERVER) .*")) {
            for(EditText field:new EditText[]{apn,apnUser,apnPass,server}) {String text=field.getText().toString();restore.add(()->field.setText(text));}
            boolean bt=bluetooth.isChecked(),roam=roaming.isChecked();
            restore.add(()->{bluetooth.setChecked(bt);roaming.setChecked(roam);});
        }
        return ()->{for(Runnable action:restore)action.run();};
    }
    private void refresh() {refresh(null);}
    private void refresh(Runnable keepDrafts) {
        if(remoteAvailable()){remoteDrafts=keepDrafts;remoteSync("GET SETTINGS");return;}
        if(!ble.ready() || nonce==null || (!setup && !authenticated)) {state("Откройте «Подключение» и подключите трекер");return;}
        settingsLoaded=false;configReply=null;networkReply=null;phonesReply=null;updateAccessUi();confirmed.setText("Читаю настройки с устройства…");
        send("GET CONFIG",response->{
            if(!response.startsWith("OK")) return;
            configReply=response;applyConfig(response);
        });
        send("GET NETWORK",response->{if(response.startsWith("OK")){networkReply=response;networkFields(response);}});
        send("GET PHONES",response->{
            if(!response.startsWith("OK")) return;
            phonesReply=response;applyPhones(response);
            rememberSnapshot();
            if(keepDrafts!=null)keepDrafts.run();
            settingsLoaded=true;updateAccessUi();
            confirmed.setText("Настройки получены с трекера");
            state("Настройки прочитаны");
        });
    }
    private void networkFields(String response) {
        if(!response.startsWith("OK")) return;
        Map<String,String> values=Protocol.fields(response);
        apn.setText(emptyDash(values.get("apn")));server.setText(emptyDash(values.get("server")));apnUser.setText(emptyDash(values.get("user")));
        provider.setSelection(0);apnPass.setText("");
        apnPasswordState.setText("1".equals(values.get("pass_set"))?"Пароль сохранён. Оставьте поле пустым, чтобы не менять.":"Пароль не задан");
    }
    private static String emptyDash(String value) {return value==null || value.equals("-")?"":value;}
    private void applyConfig(String response) {
        Map<String,String> fields=Protocol.fields(response);refreshing=true;
        try {
            setInterval(recordInterval,fields.get("record"));setInterval(sendInterval,fields.get("send"));
            bluetooth.setChecked("1".equals(fields.get("bt")));roaming.setChecked("1".equals(fields.get("roaming")));
            pinState.setText("1".equals(fields.get("pin_set"))?"PIN установлен. Чтобы изменить его, введите новый.":"При первой настройке задайте PIN. В остальных случаях оставьте поле пустым, чтобы сохранить прежний.");
            confirmed.setTag(fields.get("rev"));
        } finally {refreshing=false;}
    }
    private void applyPhones(String response) {
        Map<String,String> values=Protocol.fields(response);
        savedOwner=emptyDash(values.get("owner"));owner.setText(savedOwner);
        for(int i=0;i<trustedPhones.length;i++) trustedPhones[i].setText(emptyDash(values.get("p"+(i+2))));
    }
    private void rememberSnapshot() {
        if(configReply==null || networkReply==null || phonesReply==null) return;
        savedSettings.clear();
        Map<String,String> c=Protocol.fields(configReply),n=Protocol.fields(networkReply),p=Protocol.fields(phonesReply);
        savedSettings.put("OWNER",p.get("owner"));
        savedSettings.put("RECORD_INTERVAL",c.get("record"));savedSettings.put("SEND_INTERVAL",c.get("send"));
        savedSettings.put("BT","1".equals(c.get("bt"))?"ON":"OFF");savedSettings.put("ROAMING","1".equals(c.get("roaming"))?"ON":"OFF");
        savedSettings.put("APN",n.get("apn"));savedSettings.put("APN_USER",n.get("user"));savedSettings.put("SERVER",n.get("server"));
        if(!"1".equals(n.get("pass_set"))) savedSettings.put("APN_PASS","-");
        for(int i=2;i<=5;i++) savedSettings.put("PHONE"+i,emptyDash(p.get("p"+i)).isEmpty()?"-":p.get("p"+i));
        hasSnapshot=!savedOwner.isEmpty();
        cache.edit().putString("config",configReply).putString("network",networkReply).putString("phones",phonesReply).putString("device",profileAddress).apply();
    }
    private void restoreSnapshot() {
        configReply=cache.getString("config",null);networkReply=cache.getString("network",null);phonesReply=cache.getString("phones",null);
        profileAddress=cache.getString("device","");
        if(configReply==null || networkReply==null || phonesReply==null) return;
        try {
            applyConfig(configReply);networkFields(networkReply);applyPhones(phonesReply);rememberSnapshot();
            confirmed.setText(remoteAvailable()?"Сохранённые настройки · ожидают обновления с платы" : "Нет подключения. Показаны последние настройки. Изменения можно отправить по SMS.");
        } catch(RuntimeException e) {hasSnapshot=false;savedSettings.clear();}
    }
    private Runnable preserveEdits() {
        List<Runnable> keep=new ArrayList<>();if(!hasSnapshot)return ()->{};
        String[] names={"OWNER","APN","APN_USER","SERVER","PHONE2","PHONE3","PHONE4","PHONE5"};
        EditText[] fields={owner,apn,apnUser,server,trustedPhones[0],trustedPhones[1],trustedPhones[2],trustedPhones[3]};
        for(int i=0;i<fields.length;i++){EditText field=fields[i];String value=field.getText().toString();if(!value.equals(emptyDash(savedSettings.get(names[i]))))keep.add(()->field.setText(value));}
        for(EditText field:new EditText[]{pin,apnPass}){String value=field.getText().toString();if(!value.isEmpty())keep.add(()->field.setText(value));}
        int record=interval(recordInterval),send=interval(sendInterval);
        if(!Integer.toString(record).equals(savedSettings.get("RECORD_INTERVAL")))keep.add(()->setInterval(recordInterval,Integer.toString(record)));
        if(!Integer.toString(send).equals(savedSettings.get("SEND_INTERVAL")))keep.add(()->setInterval(sendInterval,Integer.toString(send)));
        boolean bt=bluetooth.isChecked(),roam=roaming.isChecked();
        if(bt!="ON".equals(savedSettings.get("BT")))keep.add(()->bluetooth.setChecked(bt));
        if(roam!="ON".equals(savedSettings.get("ROAMING")))keep.add(()->roaming.setChecked(roam));
        return ()->{for(Runnable action:keep)action.run();};
    }
    private void drainRemote() {
        if(remoteDeferred!=null && !remoteBusy){String command=remoteDeferred;remoteDeferred=null;remoteSync(command);}
    }
    private static boolean settingsCommand(JSONObject command) {
        String text=command.optString("text");return text.equals("GET SETTINGS") || text.startsWith("SET ");
    }
    private void remoteSync(String command) {
        if(!remoteAvailable() || remoteClosed)return;
        if(remoteBusy){if(command!=null && remoteDeferred==null){remoteDeferred=command;updateAccessUi();}return;}
        if(command!=null && command.length()>=256){state("Слишком много изменений за один раз. Сохраните параметры меньшими группами.");return;}
        remoteBusy=true;if(command!=null && command.startsWith("SET "))remoteWriting=true;if(command!=null){remoteApply=true;remoteFailure="";cache.edit().remove("failure").apply();}updateAccessUi();
        if(command!=null)confirmed.setText(hasSnapshot?"Показаны сохранённые значения · ожидаем ответ платы":"Запрашиваем настройки через сервер…");
        remoteWorker.execute(()->{
            try {
                JSONObject page=remoteApi.request("GET","/v1/devices/"+remoteDevice+"/commands",remoteSession,null);
                JSONArray commands=page.getJSONArray("commands");boolean queued=false,writing=false;
                for(int i=0;i<commands.length();i++){JSONObject item=commands.getJSONObject(i);if(settingsCommand(item) && item.optString("state").equals("queued")){queued=true;if(item.optString("text").startsWith("SET "))writing=true;}}
                String pending="";
                if(command!=null && (command.equals("GET SETTINGS")?!queued:!writing)){
                    JSONObject added=remoteApi.request("POST","/v1/devices/"+remoteDevice+"/commands",remoteSession,new JSONObject().put("text",command));pending=added.getString("id");
                    page=remoteApi.request("GET","/v1/devices/"+remoteDevice+"/commands",remoteSession,null);
                }
                JSONObject result=page;String submitted=pending;
                runOnUiThread(()->{if(remoteClosed)return;remoteBusy=false;if(!remoteAvailable())return;
                    if(!submitted.isEmpty()){remotePending=submitted;cache.edit().putString("pending",submitted).apply();}
                    showRemote(result);drainRemote();});
            } catch(Exception error){runOnUiThread(()->{if(remoteClosed)return;remoteBusy=false;remoteWriting=false;updateAccessUi();
                state(error instanceof BackendClient.Failure f && f.status==401?"Сеанс истёк. Вернитесь на карту и войдите снова.":error instanceof BackendClient.Failure f && f.code.equals("unsupported_command")?"Проверьте значения настроек: сервер отклонил команду.":"Нет подтверждения от сервера. Настройки не отмечены как сохранённые; проверка повторится автоматически.");drainRemote();});}
        });
    }
    private void showRemote(JSONObject page) {
        JSONArray commands=page.optJSONArray("commands");remoteWaiting=false;remoteWriting=false;boolean savedWrite=false;String failure="";
        if(commands!=null)for(int i=0;i<commands.length();i++){
            JSONObject item=commands.optJSONObject(i);if(!settingsCommand(item))continue;
            String state=item.optString("state");
            if(state.equals("queued")){remoteWaiting=true;if(item.optString("text").startsWith("SET "))remoteWriting=true;if(remotePending.isEmpty()){remotePending=item.optString("id");remoteApply=true;cache.edit().putString("pending",remotePending).apply();}}
            if(item.optString("id").equals(remotePending) && !state.equals("queued")){
                if(state.equals("failed"))failure=item.optString("result");
                if(state.equals("completed") && item.optString("text").startsWith("SET "))savedWrite=true;
                remotePending="";cache.edit().remove("pending").apply();
            }
        }
        JSONObject snapshot=page.optJSONObject("settings");
        if(!remoteWriting && snapshot!=null && !snapshot.optString("command_id").equals(remoteLast) && (remoteApply || !hasSnapshot)) {
            try {
                String reply=snapshot.getString("result");Map<String,String> values=Protocol.fields(reply);
                if(!"1".equals(values.get("settings")) || !values.containsKey("owner") || !values.containsKey("server"))throw new IllegalArgumentException();
                Runnable keep=savedWrite?remoteDrafts:preserveEdits();
                configReply=reply;networkReply=reply;phonesReply=reply;applyConfig(reply);networkFields(reply);applyPhones(reply);rememberSnapshot();
                remoteLast=snapshot.getString("command_id");remoteReceived=snapshot.getString("received_at");settingsLoaded=true;
                cache.edit().putString("snapshot_id",remoteLast).putString("received",remoteReceived).apply();
                if(savedWrite)pin.setText("");if(keep!=null)keep.run();if(savedWrite)remoteDrafts=null;
            }catch(Exception error){state("Ответ платы неполный. Обновите настройки.");}
        }
        if(!remoteWaiting)remoteApply=false;
        String date=remoteReceived;
        try{date=java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").withZone(java.time.ZoneId.systemDefault()).format(Instant.parse(remoteReceived));}catch(Exception ignored){}
        confirmed.setText(remoteWaiting?(remoteWriting?"Изменения ожидают подтверждения платы":hasSnapshot?"Обновляем с платы · можно редактировать сохранённые значения":"Ждём первую загрузку настроек с платы"):hasSnapshot?"Подтверждено платой: "+date:"Настройки ещё не получены. Нажмите «Обновить с трекера».");
        if(!failure.isEmpty()){remoteFailure=failure;cache.edit().putString("failure",failure).apply();}
        if(!remoteFailure.isEmpty())state(remoteFailure.contains("EXECUTION_INTERRUPTED")?"Питание прервалось во время команды. Результат неизвестен — перечитайте настройки.":"Плата отклонила изменение: "+remoteFailure);
        else if(!remoteWaiting && hasSnapshot)state(null);
        updateAccessUi();
    }
    private void offerSms(String command) {
        try {Protocol.requireSingleSms(command);} catch(IllegalArgumentException e) {state(e.getMessage());return;}
        EditText number=new EditText(this);number.setInputType(InputType.TYPE_CLASS_PHONE);
        number.setHint("Номер SIM трекера · +48…");number.setText(cache.getString("sms_"+profileAddress,""));number.setSaveEnabled(false);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Отправить изменения по SMS?")
            .setMessage("Нет соединения с трекером. Можно отправить изменения по SMS с телефона владельца. Отправку подтвердите в SMS-приложении, затем дождитесь ответа трекера.")
            .setView(number).setPositiveButton("Подготовить SMS",null).setNegativeButton("Отмена",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            try {
                String target=Protocol.phone(number.getText().toString());
                Intent intent=new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+target));intent.putExtra("sms_body",command);
                startActivity(intent);cache.edit().putString("sms_"+profileAddress,target).apply();dialog.dismiss();
                confirmed.setText("SMS подготовлено · применение не подтверждено. Проверьте ответ трекера; при подключении перечитайте настройки.");
                state("Отправку подтвердите в SMS-приложении");
            } catch(ActivityNotFoundException e) {number.setError("На этом устройстве нет SMS-приложения");}
              catch(IllegalArgumentException e) {number.setError(e.getMessage());}
        }));
        dialog.show();
    }
    @SuppressLint("SetJavaScriptEnabled")
    private void configureMap() {
        map.getSettings().setUserAgentString(map.getSettings().getUserAgentString()+" SpurtrakAndroid/0.4.0 (pl.pasha.spurtrak)");
        map.getSettings().setJavaScriptEnabled(true);map.getSettings().setAllowFileAccess(false);map.getSettings().setAllowContentAccess(false);map.getSettings().setGeolocationEnabled(false);
        map.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(map,false);
        map.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){Uri uri=request.getUrl();return !("https".equals(uri.getScheme()) && "www.openstreetmap.org".equals(uri.getHost()));}
        });
    }
    private void showLocation(String response) {
        if(!response.startsWith("OK")) {location.setText(response.equals("ERR NO_FIX")?"Трекер ещё не получил координаты GPS":response);return;}
        try {
            Map<String,String> values=Protocol.fields(response);double lat=Double.parseDouble(values.get("lat")),lon=Double.parseDouble(values.get("lon"));
            long age=Long.parseLong(values.get("age"));if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)throw new IllegalArgumentException();
            location.setText(String.format(Locale.getDefault(),"%s\n%.6f, %.6f",age>60?"Последняя точка получена "+(age/60)+" мин. назад":"Положение обновлено "+age+" сек. назад",lat,lon));
            map.setVisibility(View.VISIBLE);
            if(Double.isNaN(lastLat)||Math.abs(lastLat-lat)>0.00005||Math.abs(lastLon-lon)>0.00005){
                lastLat=lat;lastLon=lon;
                String url=String.format(Locale.ROOT,"https://www.openstreetmap.org/export/embed.html?bbox=%.6f%%2C%.6f%%2C%.6f%%2C%.6f&layer=mapnik&marker=%.6f%%2C%.6f",Math.max(-180,lon-.005),Math.max(-85,lat-.003),Math.min(180,lon+.005),Math.min(85,lat+.003),lat,lon);
                map.loadUrl(url);
            }
        }catch(Exception e){location.setText("Некорректный ответ о координатах");}
    }
    @Override protected void onResume(){super.onResume();if(!DashboardActivity.hasSession(this)){finish();return;}resumed=true;timer.postDelayed(poll,10000);timer.postDelayed(remotePoll,5000);if(map!=null)map.onResume();}
    @Override protected void onPause(){resumed=false;timer.removeCallbacks(poll);timer.removeCallbacks(remotePoll);if(map!=null)map.onPause();super.onPause();}
    @Override protected void onDestroy(){remoteClosed=true;remoteWorker.shutdownNow();timer.removeCallbacks(remotePoll);if(ble!=null)ble.close();if(map!=null)map.destroy();clearKey();super.onDestroy();}
}
