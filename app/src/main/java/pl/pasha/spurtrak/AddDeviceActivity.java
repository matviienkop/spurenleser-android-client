package pl.pasha.spurtrak;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.BluetoothDevice;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@SuppressLint("MissingPermission")
public final class AddDeviceActivity extends Activity implements BleClient.Listener {
    private BleClient ble;
    private KeyStore keys,drafts;
    private String userID="";
    private boolean formVisible,completed;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final BackendClient api=new BackendClient();
    private LinearLayout body, found;
    private TextView status;
    private EditText name,owner,pin,sim,apn,user,pass;
    private Spinner record,upload;
    private Switch roaming;
    private Button submit;
    private String session="",id="",nonce="";
    private byte[] key;
    private long sequence;
    private boolean setup,busy,closed;
    private Map<String,String> identity,config,network;
    private String titleValue,simValue;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        try {
            if(!DashboardActivity.hasSession(this)) {finish();return;}
            String saved=new KeyStore(this,"spurtrak-account-v1","account_session").load(BackendClient.BASE_URL);
            session=new JSONObject(saved).getString("access_token");
            userID=new JSONObject(saved).getString("user_id");
        } catch(Exception error) {finish();return;}
        keys=new KeyStore(this);drafts=new KeyStore(this,"spurtrak-onboarding-drafts-v1","onboarding_drafts");ble=new BleClient(this,this);searchPage();
    }
    private int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
    private void page(String title) {
        formVisible=false;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),0,dp(16),0);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(16)+i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),dp(16)+i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));setContentView(root);
        label(title,24);status=label("",16);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }
    private TextView label(String text,int size) {TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setPadding(0,dp(8),0,dp(8));body.addView(v);return v;}
    private Button button(String text,Runnable action) {Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(48));body.addView(b);b.setOnClickListener(v->action.run());return b;}
    private EditText field(String label,String value,int type) {TextView caption=label(label,16);EditText v=new EditText(this);v.setId(View.generateViewId());caption.setLabelFor(v.getId());v.setInputType(type);v.setSingleLine(true);v.setSaveEnabled(false);v.setText(value);body.addView(v);return v;}
    private void searchPage() {
        page("Добавить трекер");label("Включите трекер и держите его рядом. Интернет нужен телефону для привязки к аккаунту.",16);
        button("Найти по Bluetooth",this::scan);found=new LinearLayout(this);found.setOrientation(LinearLayout.VERTICAL);body.addView(found);button("Назад к карте",this::finish);
    }
    private void scan() {
        String permission=Build.VERSION.SDK_INT>=31?Manifest.permission.BLUETOOTH_SCAN:Manifest.permission.ACCESS_FINE_LOCATION;
        if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED || (Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)) {
            requestPermissions(Build.VERSION.SDK_INT>=31?new String[]{permission,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{permission},1);return;
        }
        found.removeAllViews();ble.scan();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {super.onRequestPermissionsResult(code,permissions,grants);if(code==1 && grants.length>0 && Arrays.stream(grants).allMatch(g->g==PackageManager.PERMISSION_GRANTED))scan();else state("Для поиска разрешите доступ к Bluetooth в настройках Android.");}
    @Override public void state(String value) {if(!closed)status.setText(value);}
    @Override public void found(BluetoothDevice device,String title) {
        Button item=new Button(this);item.setText(title+" · "+device.getAddress().substring(12));item.setAllCaps(false);found.addView(item);
        item.setOnClickListener(v->{if(busy)return;busy=true;ble.connect(device);});
    }
    @Override public void connected() {busy=false;handshake(this::readDevice);}
    @Override public void disconnected() {busy=false;nonce="";if(submit!=null)submit.setEnabled(false);if(!closed)state("Связь прервана. Вернитесь к поиску и подключитесь снова; сохранённые настройки останутся.");}
    private void enableForm(View view,boolean enabled) {view.setEnabled(enabled);if(view instanceof android.view.ViewGroup group)for(int i=0;i<group.getChildCount();i++)enableForm(group.getChildAt(i),enabled);}
    private void fail(String text) {busy=false;enableForm(body,true);state(text);if(submit!=null)submit.setEnabled(ble.ready()&&!nonce.isEmpty());}
    private void handshake(Runnable done) {
        ble.request("CHALLENGE",reply->{
            if(closed)return;
            Map<String,String> values=Protocol.fields(reply);nonce=values.getOrDefault("nonce","");sequence=0;setup="1".equals(values.get("setup"));
            if(!reply.startsWith("HELLO ") || !nonce.matches("[0-9a-f]{32}")) {fail("Устройство не ответило. Подключитесь снова.");return;}
            if(setup) {key=null;done.run();return;}
            String secret=keys.load(ble.deviceAddress());
            if(secret==null) {
                page("Подтвердите доступ");label("Трекер уже настроен. Вставьте BLE-ключ из ответа на GET BLEKEY, отправленного с телефона владельца.",16);
                EditText access=field("Ключ доступа","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                button("Продолжить",()->{try {String value=access.getText().toString().trim();if(!value.matches("[0-9a-fA-F]{64}"))throw new IllegalArgumentException();key=Protocol.unhex(value);send("GET CONFIG",r->{try{keys.save(ble.deviceAddress(),value);done.run();}catch(Exception e){fail("Не удалось сохранить ключ доступа.");}});}catch(Exception e){fail("Нужен ключ из 64 hex-символов.");}});
                button("Вернуться к поиску",()->{ble.disconnect();searchPage();});return;
            }
            try{key=Protocol.unhex(secret);done.run();}catch(Exception e){fail("Не удалось прочитать ключ доступа.");}
        });
    }
    private void send(String command,Consumer<String> done) {
        if(closed)return;
        try {
            boolean secured=!setup;long seq=secured?++sequence:0;String challenge=nonce;byte[] signingKey=key;
            String wire=secured?Protocol.request(signingKey,challenge,seq,command):command;
            ble.request(wire,raw->{
                if(closed)return;
                try {
                    String reply=secured?Protocol.verify(signingKey,challenge,seq,raw):raw;
                    if(!reply.startsWith("OK")) {fail("Трекер не подтвердил действие. Переподключитесь и повторите настройку.");return;}
                    done.accept(reply);
                }catch(Exception e){fail("Не удалось подтвердить ответ трекера. Подключитесь снова.");}
            });
        }catch(Exception e){fail("Нет подтверждённого доступа к трекеру. Подключитесь снова.");}
    }
    private void readDevice() {
        state("Читаю устройство и сохранённые настройки…");
        send("IDENTIFY",r->{identity=Protocol.fields(r);id=identity.getOrDefault("id","");
            if(!id.matches("[0-9a-f]{12}") || !"1".equals(identity.get("cloud"))) {fail("Трекер ещё не подготовлен для Spurtrak. Требуется подготовка прошивки.");return;}
            send("GET CONFIG",c->{config=Protocol.fields(c);send("GET NETWORK",n->{network=Protocol.fields(n);form();});});
        });
    }
    private String text(Map<String,String> values,String key) {String s=values.getOrDefault(key,"");return s.equals("-")?"":s;}
    private Spinner interval(String caption,String value) {
        label(caption,16);List<String> values=new ArrayList<>(Arrays.asList("5","10","15","30","60","120","300","600","900","1800","3600"));if(!values.contains(value))values.add(value);
        Spinner spinner=new Spinner(this);spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));spinner.setSelection(values.indexOf(value));body.addView(spinner);return spinner;
    }
    private void form() {
        page("Настройка трекера");label("Устройство "+id+(setup?" · новое":" · уже настроено"),16);
        name=field("Название трекера","Мой трекер",InputType.TYPE_CLASS_TEXT);
        sim=field("Номер SIM трекера (необязательно)",text(identity,"sim_phone"),InputType.TYPE_CLASS_PHONE);
        label(sim.getText().length()==0?"SIM не сообщила номер. Можно ввести вручную или пропустить.":"Номер получен из SIM. Проверьте его перед сохранением.",14);
        if(setup) {owner=field("Телефон владельца для SMS-команд","",InputType.TYPE_CLASS_PHONE);pin=field("PIN для SMS-доступа (6–8 цифр)","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);}
        else label("Телефон владельца и PIN останутся прежними.",14);
        label("Оператор SIM",16);Spinner provider=new Spinner(this);provider.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,ProviderCatalog.POLAND));body.addView(provider);
        apn=field("APN",text(network,"apn"),InputType.TYPE_CLASS_TEXT);
        user=field("Логин APN (необязательно)",text(network,"user"),InputType.TYPE_CLASS_TEXT);
        pass=field("Пароль APN (пусто — сохранить прежний)","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int index,long item){if(index>0){ProviderCatalog.Profile profile=ProviderCatalog.POLAND[index];apn.setText(profile.apn());user.setText(profile.username());pass.setText(profile.password());}}});
        roaming=new Switch(this);roaming.setText("Мобильные данные в роуминге");roaming.setChecked("1".equals(config.get("roaming")));body.addView(roaming);
        record=interval("Записывать координаты каждые, секунд",config.getOrDefault("record","10"));upload=interval("Будущий интервал отправки, секунд",config.getOrDefault("send","60"));
        label("Адрес сервера приложения будет передан трекеру: "+BackendClient.BASE_URL+". Координаты появятся после выхода устройства в интернет.",14);
        submit=button("Сохранить и добавить",this::save);
        button("Вернуться к поиску",()->{if(!busy){rememberDraft();ble.disconnect();searchPage();}});
        formVisible=true;restoreDraft();
    }
    private String atom(EditText field,int max,boolean emptyAllowed) {
        String s=field.getText().toString().trim();if(s.isEmpty()&&emptyAllowed)return "-";
        if(s.isEmpty()||s.length()>max||!s.matches("[!-~]+"))throw new IllegalArgumentException("Проверьте APN: только латинские символы без пробелов.");return s;
    }
    private void save() {
        if(busy)return;
        try {
            titleValue=name.getText().toString().trim();if(titleValue.isEmpty()||titleValue.getBytes(StandardCharsets.UTF_8).length>100)throw new IllegalArgumentException("Введите название до 100 байт.");
            simValue=sim.getText().toString().trim();if(!simValue.isEmpty())simValue=Protocol.phone(simValue);
            List<String> commands=new ArrayList<>();
            String apnValue=atom(apn,63,false),userValue=atom(user,31,true),passValue=atom(pass,31,true);
            if(setup) {
                String number=Protocol.phone(owner.getText().toString()),code=pin.getText().toString();
                if(!code.matches("[0-9]{6,8}"))throw new IllegalArgumentException("PIN должен содержать 6–8 цифр.");
                byte[] generated=new byte[32];new SecureRandom().nextBytes(generated);String secret=Protocol.hex(generated);
                keys.save(ble.deviceAddress(),secret);
                commands.add("SET OWNER "+number+" PIN "+code+" BLE_KEY "+secret);
            }
            commands.add("SET APN "+apnValue+" APN_USER "+userValue+(passValue.equals("-")?"":" APN_PASS "+passValue));
            commands.add("SET SERVER "+BackendClient.BASE_URL+" RECORD_INTERVAL "+record.getSelectedItem()+" SEND_INTERVAL "+upload.getSelectedItem()+" ROAMING "+(roaming.isChecked()?"ON":"OFF"));
            busy=true;enableForm(body,false);state("Проверяю доступность привязки…");
            network("/v1/devices/challenge",new JSONObject().put("device_id",id),challenge->saveNext(commands,0));
        }catch(Exception e){fail(e.getMessage()==null?"Проверьте поля настройки.":e.getMessage());}
    }
    private void saveNext(List<String> commands,int index) {
        if(index==commands.size()) {
            send("GET CONFIG",c->{Map<String,String> read=Protocol.fields(c);
                if(!"1".equals(read.get("owner_set")) || !record.getSelectedItem().toString().equals(read.get("record")) || !upload.getSelectedItem().toString().equals(read.get("send")) || !(roaming.isChecked()?"1":"0").equals(read.get("roaming"))) {fail("Настройки не совпали с прочитанными. Повторите настройку.");return;}
                send("GET NETWORK",n->{Map<String,String> readNetwork=Protocol.fields(n);if(!BackendClient.BASE_URL.equals(readNetwork.get("server")) || !apn.getText().toString().trim().equals(readNetwork.get("apn"))) {fail("Трекер не сохранил параметры связи.");return;}claim();});});return;
        }
        state("Сохраняю настройки на трекере…");boolean first=setup;
        send(commands.get(index),reply->{if(first)handshake(()->saveNext(commands,index+1));else saveNext(commands,index+1);});
    }
    private void claim() {
        state("Настройки сохранены. Подтверждаю привязку к аккаунту…");
        try{network("/v1/devices/challenge",new JSONObject().put("device_id",id),c->{
            String challenge=c.optString("challenge");if(!challenge.matches("[0-9a-f]{64}")){fail("Некорректный ответ сервера.");return;}
            send("CLAIM "+challenge,proof->{try{network("/v1/devices/claim-bluetooth",new JSONObject().put("device_id",id).put("challenge",challenge).put("proof",Protocol.fields(proof).get("proof")).put("name",titleValue).put("sim_phone",simValue),this::success);}catch(Exception e){fail("Не удалось подготовить привязку.");}});
        });}catch(Exception e){fail("Не удалось подготовить привязку.");}
    }
    private void success(JSONObject device) {
        completed=true;drafts.remove(BackendClient.BASE_URL+":"+userID+":"+id);
        busy=false;String number=device.optString("sim_phone",simValue);
        getSharedPreferences("settings_cache",MODE_PRIVATE).edit().putString("sms_"+ble.deviceAddress(),number).apply();
        page("Трекер добавлен");state("Настройки сохранены на устройстве. Трекер привязан к вашему аккаунту.");
        label("Трекер отправит накопленные данные при доступной мобильной сети. Последнее положение появится на карте после подтверждённой передачи.",16);
        if(!number.isEmpty())label("Номер SIM трекера: "+number,16);
        send("STATUS",reply->{Map<String,String> v=Protocol.fields(reply);label("SIM: "+("1".equals(v.get("sim"))?"готова":"проверяется")+" · сеть: "+("1".equals(v.get("net"))?"зарегистрирована":"проверяется")+" · GPS: "+("1".equals(v.get("fix"))?"координаты получены":"ожидаем спутники"),16);});
        button("Открыть карту",()->{setResult(RESULT_OK,new Intent().putExtra("device_id",id));finish();});
    }
    private void network(String path,JSONObject input,Consumer<JSONObject> done) {
        worker.execute(()->{try{JSONObject result=api.request("POST",path,session,input);runOnUiThread(()->{if(!closed)done.accept(result);});}
        catch(Exception e){runOnUiThread(()->{if(closed)return;String message="Нет ответа сервера. Проверьте интернет и повторите; сохранённые настройки не потеряются.";
            if(e instanceof BackendClient.Failure f){if(f.status==401)message="Сеанс истёк. Вернитесь к карте и войдите снова.";else if(f.code.equals("claim_unavailable"))message="Устройство не подготовлено для сервиса или принадлежит другому аккаунту.";else if(f.code.equals("challenge_expired"))message="Время подтверждения истекло. Повторите добавление.";else if(f.code.equals("invalid_device_proof"))message="Сервер не подтвердил подлинность трекера.";}
            fail(message);});}});
    }
    private void rememberDraft() {
        if(!formVisible || completed || drafts==null || id.isEmpty())return;
        try {
            JSONObject draft=new JSONObject().put("name",name.getText()).put("sim",sim.getText()).put("apn",apn.getText()).put("user",user.getText()).put("pass",pass.getText()).put("roaming",roaming.isChecked()).put("record",record.getSelectedItem().toString()).put("upload",upload.getSelectedItem().toString());
            if(setup && owner!=null && pin!=null)draft.put("owner",owner.getText()).put("pin",pin.getText());
            drafts.save(BackendClient.BASE_URL+":"+userID+":"+id,draft.toString());
        }catch(Exception e){state("Не удалось сохранить черновик. Не закрывайте форму до завершения настройки.");}
    }
    private void restoreDraft() {
        try {
            String saved=drafts.load(BackendClient.BASE_URL+":"+userID+":"+id);if(saved==null)return;JSONObject d=new JSONObject(saved);
            name.setText(d.optString("name"));sim.setText(d.optString("sim"));apn.setText(d.optString("apn"));user.setText(d.optString("user"));pass.setText(d.optString("pass"));roaming.setChecked(d.optBoolean("roaming"));
            if(setup){owner.setText(d.optString("owner"));pin.setText(d.optString("pin"));}
            selectInterval(record,d.optString("record"));selectInterval(upload,d.optString("upload"));
            state("Восстановлен ваш черновик. Проверьте настройки перед сохранением.");
        }catch(Exception e){state("Черновик недоступен. Показаны настройки устройства.");}
    }
    private void selectInterval(Spinner spinner,String value) {for(int i=0;i<spinner.getCount();i++)if(value.equals(spinner.getItemAtPosition(i).toString())){spinner.setSelection(i);return;}}
    @Override protected void onPause() {rememberDraft();super.onPause();}
    @Override protected void onDestroy() {closed=true;if(ble!=null)ble.close();if(key!=null)Arrays.fill(key,(byte)0);worker.shutdownNow();super.onDestroy();}
}
