package pl.pasha.spurenleser;

import android.app.Activity;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textfield.TextInputEditText;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.ClearCredentialException;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import org.json.JSONObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AccountPanel {
    private final Activity activity;
    private final LinearLayout parent;
    private final BackendClient api = new BackendClient();
    private final String server=BackendClient.BASE_URL;
    private final KeyStore store;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final CancellationSignal cancellation = new CancellationSignal();
    private final List<Button> buttons = new ArrayList<>();
    private final TextView status;
    private final EditText email, password, newPassword;
    private final Button changePassword, logout;
    private final java.util.function.Consumer<String> signedIn;
    private final Runnable signedOut;
    private boolean registering;
    private final boolean profile;
    private volatile String token = "";
    private boolean waitingGoogle;
    private volatile boolean closed;

    AccountPanel(Activity activity, LinearLayout parent, boolean profile, java.util.function.Consumer<String> signedIn, Runnable signedOut) {
        this.profile = profile; this.signedIn = signedIn; this.signedOut = signedOut;
        this.activity = activity; this.parent = parent;
        store = new KeyStore(activity, "spurenleser-account-v1", "account_session");
        TextView title = label(profile ? "Профиль" : "Добро пожаловать"); title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium);
        label(profile ? "Управление аккаунтом Spurenleser" : "Войдите, чтобы видеть свои трекеры и маршруты");
        status = label("Вход не выполнен");
        Button googleButton = button("Войти через Google", this::google);
        googleButton.setVisibility(profile ? View.GONE : View.VISIBLE);
        email = field("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = field(profile ? "Текущий пароль" : "Пароль", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Button login = button("Войти", () -> {
            String address = email.getText().toString().trim(); String secret = password.getText().toString();
            password.setText("");
            run(() -> {
                JSONObject credentials = new JSONObject().put("email", address).put("password", secret);
                if (registering) api.request("POST", "/v1/auth/register", "", credentials);
                accept(api.request("POST", "/v1/auth/login", "", credentials));
            });
        });
        login.setVisibility(profile ? View.GONE : View.VISIBLE);
        Button register = button("Создать аккаунт", () -> {
            registering = !registering;
            title.setText(registering ? "Создать аккаунт" : "Добро пожаловать");
            login.setText(registering ? "Создать аккаунт и войти" : "Войти");
            password.setText("");
            status.setText(registering ? "Пароль: 12–72 байта. Для Google регистрация не нужна." : "Вход не выполнен");
            for (Button b : buttons) if (b.getTag() != null && b.getTag().equals("registration")) b.setText(registering ? "Уже есть аккаунт? Войти" : "Создать аккаунт");
        });
        register.setTextColor(Design.primary(activity));register.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Design.color(activity,com.google.android.material.R.attr.colorSurfaceContainerLow)));
        register.setTag("registration"); register.setVisibility(profile ? View.GONE : View.VISIBLE);
        email.setVisibility(profile ? View.GONE : View.VISIBLE);
        ((View) email.getTag()).setVisibility(profile ? View.GONE : View.VISIBLE);
        newPassword = field("Новый пароль (от 12 символов)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        changePassword = button("Изменить пароль", () -> {
            String old = password.getText().toString(); String next = newPassword.getText().toString();
            password.setText(""); newPassword.setText("");
            run(() -> accept(api.request("POST", "/v1/auth/password", token, new JSONObject().put("current_password", old).put("new_password", next))));
        });
        TextView passwordHelp = label("В течение 10 минут после входа через Google пароль можно изменить без старого. Смена завершит остальные сеансы.");
        newPassword.setVisibility(profile ? View.VISIBLE : View.GONE);
        ((View) newPassword.getTag()).setVisibility(profile ? View.VISIBLE : View.GONE);
        passwordHelp.setVisibility(profile ? View.VISIBLE : View.GONE);
        logout = button("Выйти из аккаунта", () -> {
            String revokedToken = token;
            store.remove(server); token = "";
            CredentialManager.create(activity).clearCredentialStateAsync(new ClearCredentialStateRequest(), new CancellationSignal(),
                activity::runOnUiThread, new CredentialManagerCallback<Void, ClearCredentialException>() {
                    @Override public void onResult(Void result) { }
                    @Override public void onError(ClearCredentialException error) { }
                });
            signedOut.run();
            ExecutorService revoke = Executors.newSingleThreadExecutor();
            revoke.execute(() -> {
                try { api.request("POST", "/v1/auth/logout", revokedToken, new JSONObject()); }
                catch (Exception error) {
                    if (!(error instanceof BackendClient.Failure failure && failure.status == 401)) activity.runOnUiThread(() -> {
                        if (!activity.isDestroyed()) android.widget.Toast.makeText(activity,"Вы вышли на этом устройстве. Сервер не подтвердил завершение сеанса.",android.widget.Toast.LENGTH_LONG).show();
                    });
                } finally { revoke.shutdown(); }
            });
        });
        update();
        run(() -> {
            String saved = store.load(server);
            if (saved == null) return;
            JSONObject session = new JSONObject(saved);
            if (!Instant.parse(session.getString("expires_at")).isAfter(Instant.now())) {
                store.remove(server); return;
            }
            token = session.getString("access_token");
            try { if (!profile) api.request("GET", "/v1/devices", token, null); }
            catch (BackendClient.Failure e) {
                if (e.status == 401) { token = ""; store.remove(server); }
                throw e;
            }
            activity.runOnUiThread(() -> { if (!closed) { status.setText("Вход выполнен"); signedIn.accept(token); } });
        });
    }
    private void google() {
        run(() -> {
            JSONObject challenge = api.request("POST", "/v1/auth/google/challenge", "", new JSONObject());
            String nonce = challenge.getString("nonce");
            GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(
                new GetSignInWithGoogleOption.Builder(challenge.getString("client_id")).setNonce(nonce).build()).build();
            activity.runOnUiThread(() -> {
                if (closed) return;
                waitingGoogle = true; busy(true);
                CredentialManager.create(activity).getCredentialAsync(activity, request, cancellation,
                    activity::runOnUiThread, new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                        @Override public void onResult(GetCredentialResponse result) {
                            if (closed) return;
                            waitingGoogle = false;
                            try {
                                if (!(result.getCredential() instanceof CustomCredential credential)) throw new IllegalStateException();
                                String idToken = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
                                run(() -> accept(api.request("POST", "/v1/auth/google", "", new JSONObject().put("nonce", nonce).put("id_token", idToken))));
                            } catch (Exception e) { status.setText("Не удалось прочитать ответ Google"); busy(false); }
                        }
                        @Override public void onError(GetCredentialException error) {
                            waitingGoogle = false;
                            if (!closed) { status.setText("Вход Google не завершён. Попробуйте ещё раз."); busy(false); }
                        }
                    });
            });
        });
    }
    private void accept(JSONObject session) throws Exception {
        store.save(server, session.toString());
        token = session.getString("access_token");
        activity.runOnUiThread(() -> { if (!closed) { status.setText("Вход выполнен"); signedIn.accept(token); } });
    }
    private interface Work { void execute() throws Exception; }
    private void run(Work work) {
        busy(true);
        worker.execute(() -> {
            try { work.execute(); }
            catch (Exception error) {
                activity.runOnUiThread(() -> { if (!closed) status.setText(message(error)); });
            } finally { activity.runOnUiThread(() -> { if (!closed) busy(waitingGoogle); }); }
        });
    }
    private String message(Exception error) {
        if (error instanceof BackendClient.Failure failure) return switch (failure.code) {
            case "google_login_not_configured" -> "Google-вход ещё не настроен на сервере. Нужен OAuth Client ID.";
            case "account_exists" -> "Этот email уже зарегистрирован. Войдите в аккаунт.";
            case "invalid_credentials" -> "Неверный email или пароль";
            case "invalid_password_format", "invalid_credentials_format" -> "Проверьте email: пароль должен быть от 12 символов и не слишком длинным";
            case "password_or_recent_google_login_required" -> "Введите текущий пароль или заново войдите через Google";
            case "rate_limited" -> "Слишком много попыток. Подождите несколько минут.";
            case "email_ownership_verification_required" -> "Для объединения этого email нужно отдельное подтверждение владения";
            default -> failure.status == 401 ? "Сеанс истёк. Войдите снова." : "Сервер временно недоступен. Попробуйте позже.";
        };
        return "Не удалось подключиться или сохранить вход. Проверьте интернет и повторите.";
    }
    private TextView label(String text) { TextView view = new TextView(activity); view.setText(text); view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge); view.setTextColor(Design.onSurface(activity)); view.setPadding(0,dp(8),0,dp(8)); parent.addView(view); return view; }
    private EditText field(String caption, int type) {
        TextInputLayout input = new TextInputLayout(activity); input.setHint(caption); input.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        TextInputEditText view = new TextInputEditText(input.getContext()); view.setId(View.generateViewId()); view.setTag(input); view.setMinHeight(dp(56)); view.setInputType(type); view.setSingleLine(true); view.setSaveEnabled(false);
        input.addView(view,new LinearLayout.LayoutParams(-1,-2)); LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1,-2); layout.setMargins(0,dp(8),0,dp(8)); parent.addView(input,layout); return view;
    }
    private Button button(String text, Runnable action) {
        Button view = new MaterialButton(activity); view.setText(text); view.setMinHeight(dp(48)); view.setAllCaps(false); view.setOnClickListener(v -> action.run()); LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1,-2); layout.setMargins(0,dp(4),0,dp(4)); parent.addView(view,layout); buttons.add(view); return view;
    }
    private void busy(boolean busy) { for (Button button : buttons) button.setEnabled(!busy); if (!busy) update(); }
    private void update() { if (changePassword != null) changePassword.setVisibility(!profile || token.isEmpty() ? View.GONE : View.VISIBLE); if (logout != null) logout.setVisibility(!profile || token.isEmpty() ? View.GONE : View.VISIBLE); }
    private int dp(int value) { return (int)(value * activity.getResources().getDisplayMetrics().density); }
    boolean back() {
        if (!registering) return false;
        for (Button button : buttons) if ("registration".equals(button.getTag())) { button.performClick(); return true; }
        return false;
    }
    void close() { closed = true; cancellation.cancel(); worker.shutdownNow(); }
}
