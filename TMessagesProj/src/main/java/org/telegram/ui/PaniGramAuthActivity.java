package org.telegram.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;

/**
 * Independent PaniGram credential screen.
 *
 * It deliberately returns RESULT_OK instead of opening Telegram's LaunchActivity:
 * the PaniGram-native home host must decide the next screen once that host is ready.
 */
public final class PaniGramAuthActivity extends Activity {
    public static final String EXTRA_START_IN_REGISTER_MODE = "panigram_register_mode";
    public static final String EXTRA_PUBLIC_ID = "panigram_public_id";

    private static final int BACKGROUND = Color.rgb(13, 12, 22);
    private static final int SURFACE = Color.rgb(28, 25, 42);
    private static final int ACCENT = Color.rgb(151, 92, 255);
    private static final int TEXT = Color.rgb(245, 242, 250);
    private static final int MUTED = Color.rgb(166, 159, 181);

    private EditText usernameInput;
    private EditText passwordInput;
    private EditText displayNameInput;
    private TextView messageView;
    private TextView modeSwitch;
    private Button submitButton;
    private ProgressBar progressBar;
    private boolean registerMode;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        registerMode = getIntent().getBooleanExtra(EXTRA_START_IN_REGISTER_MODE, false);
        Window window = getWindow();
        window.setStatusBarColor(BACKGROUND);
        window.setNavigationBarColor(BACKGROUND);
        window.getDecorView().setSystemUiVisibility(0);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        buildScreen();
        if (PaniGramRepository.getInstance().hasSession(getApplicationContext())) {
            validateSavedSession();
        }
    }

    private void validateSavedSession() {
        setBusy(true);
        PaniGramRepository.getInstance().validateSession(getApplicationContext(),
                new PaniGramRepository.Result<PaniGramModels.Profile>() {
            @Override
            public void onSuccess(PaniGramModels.Profile profile) {
                if (passwordInput != null) passwordInput.setText("");
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                setResult(RESULT_OK, new android.content.Intent()
                        .putExtra(EXTRA_PUBLIC_ID, profile.publicId));
                if (getIntent().getBooleanExtra("launch_main", false)) {
                    org.telegram.messenger.PaniGramBootstrap.ensureActivated(getApplicationContext(), 0);
                    startActivity(new android.content.Intent(PaniGramAuthActivity.this, LaunchActivity.class)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                    | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
                }
                finish();
            }

            @Override
            public void onError(int statusCode, String message) {
                if (passwordInput != null) passwordInput.setText("");
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                if (statusCode == 401) {
                    showError("Сессия завершилась. Войдите снова.");
                } else {
                    showError("Не удалось проверить сохранённую сессию: " + message);
                }
            }
        });
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(28), dp(28), dp(28), dp(24));
        root.setBackgroundColor(BACKGROUND);

        TextView logo = new TextView(this);
        logo.setText("PaniGram");
        logo.setTextColor(TEXT);
        logo.setTextSize(34);
        logo.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        logo.setGravity(Gravity.CENTER);
        root.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        TextView subtitle = new TextView(this);
        subtitle.setText("Общение начинается здесь");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        subtitleParams.bottomMargin = dp(26);
        root.addView(subtitle, subtitleParams);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(22), dp(20), dp(20));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(SURFACE);
        panel.setCornerRadius(dp(22));
        form.setBackground(panel);

        TextView title = new TextView(this);
        title.setTextColor(TEXT);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(registerMode ? "Создать аккаунт" : "Войти");
        form.addView(title, matchWrap());

        TextView hint = new TextView(this);
        hint.setTextColor(MUTED);
        hint.setTextSize(13);
        hint.setText("Логин и пароль PaniGram — не данные Telegram.");
        LinearLayout.LayoutParams hintParams = matchWrap();
        hintParams.topMargin = dp(7);
        hintParams.bottomMargin = dp(18);
        form.addView(hint, hintParams);

        usernameInput = field("Логин", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_NORMAL);
        usernameInput.setSingleLine(true);
        usernameInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(24)});
        form.addView(usernameInput, fieldParams());

        displayNameInput = field("Имя в профиле", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        displayNameInput.setSingleLine(true);
        displayNameInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(40)});
        form.addView(displayNameInput, fieldParams());

        passwordInput = field("Пароль (не менее 10 символов)", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setSingleLine(true);
        // Passwords must not be copied into Android's view-state Bundle during
        // rotation or process restoration. The user can re-enter it if needed.
        passwordInput.setSaveEnabled(false);
        form.addView(passwordInput, fieldParams());

        messageView = new TextView(this);
        messageView.setTextColor(Color.rgb(255, 133, 145));
        messageView.setTextSize(13);
        messageView.setVisibility(View.GONE);
        LinearLayout.LayoutParams messageParams = matchWrap();
        messageParams.topMargin = dp(5);
        form.addView(messageView, messageParams);

        progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                dp(28), dp(28));
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        progressParams.topMargin = dp(14);
        form.addView(progressBar, progressParams);

        submitButton = new Button(this);
        submitButton.setTextColor(Color.WHITE);
        submitButton.setText(registerMode ? "Зарегистрироваться" : "Продолжить");
        submitButton.setAllCaps(false);
        submitButton.setTextSize(15);
        submitButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        GradientDrawable buttonBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(125, 78, 232), ACCENT});
        buttonBg.setCornerRadius(dp(14));
        submitButton.setBackground(buttonBg);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        buttonParams.topMargin = dp(18);
        form.addView(submitButton, buttonParams);
        submitButton.setOnClickListener(v -> submit());

        modeSwitch = new TextView(this);
        modeSwitch.setTextColor(Color.rgb(190, 160, 255));
        modeSwitch.setTextSize(14);
        modeSwitch.setGravity(Gravity.CENTER);
        modeSwitch.setPadding(0, dp(18), 0, dp(6));
        modeSwitch.setOnClickListener(v -> {
            if (busy) return;
            registerMode = !registerMode;
            refreshMode();
        });
        form.addView(modeSwitch, matchWrap());

        root.addView(form, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView footer = new TextView(this);
        footer.setText("Независимый аккаунт PaniGram");
        footer.setTextColor(MUTED);
        footer.setTextSize(12);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = matchWrap();
        footerParams.topMargin = dp(22);
        root.addView(footer, footerParams);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(BACKGROUND);
        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);
        refreshMode();
    }

    private void refreshMode() {
        displayNameInput.setVisibility(registerMode ? View.VISIBLE : View.GONE);
        modeSwitch.setText(registerMode
                ? "Уже есть аккаунт? Войти"
                : "Нет аккаунта? Зарегистрироваться");
        submitButton.setText(registerMode ? "Зарегистрироваться" : "Продолжить");
        messageView.setVisibility(View.GONE);
    }

    private void submit() {
        if (busy) return;
        String username = usernameInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        String displayName = displayNameInput.getText().toString().trim();

        if (!username.matches("[A-Za-z0-9_]{3,24}")) {
            showError("Логин должен содержать 3–24 символа: латиницу, цифры или _.");
            return;
        }
        if (password.length() < 10 || password.length() > 128) {
            showError("Пароль должен содержать от 10 до 128 символов.");
            return;
        }
        if (registerMode && displayName.isEmpty()) displayName = username;

        setBusy(true);
        PaniGramRepository.Result<PaniGramModels.Profile> callback =
                new PaniGramRepository.Result<PaniGramModels.Profile>() {
            @Override
            public void onSuccess(PaniGramModels.Profile profile) {
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                setResult(RESULT_OK, new android.content.Intent()
                        .putExtra(EXTRA_PUBLIC_ID, profile.publicId));
                if (getIntent().getBooleanExtra("launch_main", false)) {
                    org.telegram.messenger.PaniGramBootstrap.ensureActivated(getApplicationContext(), 0);
                    startActivity(new android.content.Intent(PaniGramAuthActivity.this, LaunchActivity.class)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                    | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
                }
                finish();
            }

            @Override
            public void onError(int statusCode, String message) {
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                showError(message == null || message.isEmpty()
                        ? "Не удалось выполнить вход. Попробуйте ещё раз." : message);
            }
        };

        if (registerMode) {
            PaniGramRepository.getInstance().register(
                    getApplicationContext(), username, password, displayName, callback);
        } else {
            PaniGramRepository.getInstance().login(
                    getApplicationContext(), username, password, callback);
        }
        // The request now owns the credential it needs. Clear the editable field
        // immediately, including when the server later rejects the attempt.
        passwordInput.setText("");
    }

    @Override
    protected void onDestroy() {
        // Do not keep the entered credential in a detached Activity view.
        if (passwordInput != null) passwordInput.setText("");
        super.onDestroy();
    }

    private EditText field(String hint, int inputType) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setHintTextColor(MUTED);
        edit.setTextColor(TEXT);
        edit.setTextSize(15);
        edit.setSingleLine(true);
        edit.setInputType(inputType);
        edit.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(19, 17, 30));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.rgb(61, 54, 80));
        edit.setBackground(bg);
        return edit;
    }

    private void setBusy(boolean value) {
        busy = value;
        submitButton.setEnabled(!value);
        modeSwitch.setEnabled(!value);
        progressBar.setVisibility(value ? View.VISIBLE : View.GONE);
        submitButton.setAlpha(value ? 0.6f : 1f);
    }

    private void showError(String message) {
        messageView.setText(message);
        messageView.setVisibility(View.VISIBLE);
    }

    private LinearLayout.LayoutParams fieldParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        params.bottomMargin = dp(12);
        return params;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
