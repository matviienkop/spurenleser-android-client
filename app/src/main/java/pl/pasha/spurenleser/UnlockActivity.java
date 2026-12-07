package pl.pasha.spurenleser;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;

public final class UnlockActivity extends AppCompatActivity {
    static final String CHANGE_SETTING = "change_setting";
    private static final int AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK
            | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private BiometricPrompt prompt;
    private TextView message;
    private boolean changingSetting;
    private boolean enabling;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        changingSetting = getIntent().getBooleanExtra(CHANGE_SETTING, false);
        enabling = state == null ? !AppLock.enabled(this) : state.getBoolean("enabling");
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setText(changingSetting ? "Вход по отпечатку" : "Spurenleser заблокирован");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        content.addView(title);
        message = new TextView(this);
        message.setText("Подтвердите личность отпечатком или кодом блокировки телефона.");
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, padding, 0, padding);
        content.addView(message);
        MaterialButton retry = new MaterialButton(this);
        retry.setText(changingSetting ? (enabling ? "Включить" : "Выключить") : "Разблокировать");
        retry.setOnClickListener(view -> authenticate());
        content.addView(retry);
        if (changingSetting) {
            MaterialButton cancel = new MaterialButton(this);
            cancel.setText("Отмена");
            cancel.setOnClickListener(view -> finish());
            content.addView(cancel);
        }
        setContentView(content);
        prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        if (changingSetting) AppLock.setEnabled(UnlockActivity.this, enabling);
                        else AppLock.unlock();
                        finish();
                    }
                    @Override public void onAuthenticationError(int code, CharSequence error) {
                        message.setText(error);
                    }
                    @Override public void onAuthenticationFailed() {
                        message.setText("Отпечаток не распознан. Попробуйте ещё раз.");
                    }
                });
        if (state == null) authenticate();
    }
    private void authenticate() {
        int available = BiometricManager.from(this).canAuthenticate(
                changingSetting && enabling ? BiometricManager.Authenticators.BIOMETRIC_WEAK : AUTHENTICATORS);
        if (available != BiometricManager.BIOMETRIC_SUCCESS) {
            message.setText("Биометрия недоступна. Добавьте отпечаток и код блокировки в настройках телефона, затем повторите попытку.");
            if (changingSetting && enabling) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("Настройте биометрию")
                        .setMessage("Сначала добавьте отпечаток в настройках безопасности телефона.")
                        .setPositiveButton("Настройки телефона", (dialog, which) ->
                                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)))
                        .setNegativeButton("Отмена", null).show();
            }
            return;
        }
        prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                .setTitle(changingSetting ? (enabling ? "Включить вход по отпечатку" : "Выключить вход по отпечатку") : "Вход в Spurenleser")
                .setSubtitle("Отпечаток или код блокировки телефона")
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build());
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("enabling", enabling);
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() {
        if (changingSetting) super.onBackPressed();
        else moveTaskToBack(true);
    }
}
