package org.telegram.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.WindowCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/**
 * Independent PaniGram host with the current Android-style four-tab navigation.
 * All account and messaging data remain owned by PaniGram services.
 */
public final class PaniGramNavigationActivity extends Activity {
    private static final int REQUEST_AUTH = 8101;
    private static final String STATE_AUTH_STARTED = "panigram_auth_started";
    private static final String STATE_AUTHENTICATED = "panigram_authenticated";
    private static final String STATE_SELECTED_TAB = "panigram_selected_tab";

    private INavigationLayout navigationLayout;
    private FrameLayout rootView;
    private FrameLayout navigationHost;
    private LinearLayout bottomBar;
    private final ImageView[] tabIcons = new ImageView[4];
    private final TextView[] tabLabels = new TextView[4];
    private final View[] tabItems = new View[4];
    private boolean authStarted;
    private boolean authenticated;
    private int selectedTab;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android 15/16 edge-to-edge can otherwise draw the ActionBar beneath
        // the status icons. Keep the native content between system bars.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        int systemBarColor = color(Theme.key_actionBarDefault, 0xff202b36);
        getWindow().setStatusBarColor(systemBarColor);
        getWindow().setNavigationBarColor(systemBarColor);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        rootView = new FrameLayout(this);
        setContentView(rootView);

        if (savedInstanceState != null) {
            authStarted = savedInstanceState.getBoolean(STATE_AUTH_STARTED, false);
            authenticated = savedInstanceState.getBoolean(STATE_AUTHENTICATED, false);
            selectedTab = savedInstanceState.getInt(STATE_SELECTED_TAB, 0);
        }
        // Restore the independent PaniGram session after rotation or process recreation.
        // Never force a second login screen while a valid PaniGram token is still stored.
        if (org.telegram.messenger.PaniGramRepository.getInstance().hasSession(this)) {
            authenticated = true;
            authStarted = false;
            showPaniGramRoot();
        } else {
            authenticated = false;
            startAuthentication();
        }
    }

    private void startAuthentication() {
        if (isFinishing()) return;
        authStarted = true;
        authenticated = false;
        Intent intent = new Intent(this, PaniGramAuthActivity.class);
        startActivityForResult(intent, REQUEST_AUTH);
    }

    private void showPaniGramRoot() {
        if (isFinishing()) return;
        authenticated = true;
        if (rootView == null) {
            finish();
            return;
        }

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(color(Theme.key_windowBackgroundWhite, Color.WHITE));

        navigationHost = new FrameLayout(this);
        shell.addView(navigationHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildBottomNavigation();
        applyCachedRemoteLabels();

        rootView.removeAllViews();
        rootView.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        shell.addView(bottomBar, bottomParams);

        navigationLayout = INavigationLayout.newLayout(this, false);
        navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
        navigationHost.addView((ViewGroup) navigationLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        selectTab(selectedTab, false);
        // Deep links from every PaniGram "Stars" / "Gifts" shortcut must open
        // the independent wallet screen, never fall back to the default Chats tab.
        openWalletFromIntent(getIntent());
    }

    private void openWalletFromIntent(Intent intent) {
        if (intent == null) return;
        boolean openWallet = intent.getBooleanExtra("panigram_open_wallet", false)
                || intent.getBooleanExtra("panigram_open_gifts", false)
                || intent.getBooleanExtra("panigram_open_stars", false);
        intent.removeExtra("panigram_open_wallet");
        intent.removeExtra("panigram_open_gifts");
        intent.removeExtra("panigram_open_stars");
        if (openWallet && authenticated && navigationLayout != null) {
            navigationLayout.presentFragment(new PaniGramWalletFragment());
            setBottomNavigationVisible(false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openWalletFromIntent(intent);
    }

    private void buildBottomNavigation() {
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(dp(4), dp(3), dp(4), dp(3));
        GradientDrawable barBackground = new GradientDrawable();
        barBackground.setColor(color(Theme.key_windowBackgroundWhite, Color.WHITE));
        barBackground.setCornerRadius(0);
        bottomBar.setBackground(barBackground);
        bottomBar.setElevation(0);
        View topDivider = new View(this);
        topDivider.setBackgroundColor(color(Theme.key_divider, 0x332f3b48));
        // Keep the divider subtle; the bar itself remains a single native surface.
        bottomBar.setClipToPadding(false);

        org.json.JSONObject remoteLabels = org.telegram.messenger.PaniGramRepository.getInstance().cachedAppConfig(this).optJSONObject("labels");
        String[] labels = {
                remoteLabels == null ? "Чаты" : remoteLabels.optString("chats", "Чаты"),
                remoteLabels == null ? "Контакты" : remoteLabels.optString("contacts", "Контакты"),
                remoteLabels == null ? "Настройки" : remoteLabels.optString("settings", "Настройки"),
                remoteLabels == null ? "Профиль" : remoteLabels.optString("profile", "Профиль")
        };
        int[] icons = {R.drawable.msg_viewchats, R.drawable.msg_contacts,
                R.drawable.msg_settings, R.drawable.msg_openprofile};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setFocusable(true);
            item.setClickable(true);
            android.util.TypedValue selectable = new android.util.TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true)) {
                item.setBackgroundResource(selectable.resourceId);
            }
            LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            bottomBar.addView(item, itemParams);

            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            icon.setContentDescription(labels[i]);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(25), dp(25));
            item.addView(icon, iconParams);
            tabIcons[i] = icon;
            tabItems[i] = item;

            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextSize(10);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setIncludeFontPadding(false);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(17));
            labelParams.topMargin = dp(2);
            item.addView(label, labelParams);
            tabLabels[i] = label;

            item.setOnClickListener(v -> selectTab(tab, true));
        }
        updateTabStyles();
    }

    private void selectTab(int tab, boolean resetStack) {
        if (!authenticated || navigationLayout == null) return;
        selectedTab = Math.max(0, Math.min(3, tab));
        if (resetStack) {
            navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
        }
        BaseFragment fragment;
        switch (selectedTab) {
            case 1:
                fragment = new PaniGramContactsFragment();
                break;
            case 2:
                fragment = new PaniGramSettingsFragment();
                break;
            case 3:
                fragment = new PaniGramProfileFragment();
                break;
            default:
                fragment = new PaniGramDialogsFragment();
                break;
        }
        navigationLayout.presentFragment(fragment);
        setBottomNavigationVisible(true);
        updateTabStyles();
    }

    private void applyCachedRemoteLabels() {
        org.json.JSONObject labels = org.telegram.messenger.PaniGramRepository
                .getInstance().cachedAppConfig(this).optJSONObject("labels");
        if (labels == null) return;
        String[] keys = {"chats", "contacts", "settings", "profile"};
        String[] fallbacks = {"Чаты", "Контакты", "Настройки", "Профиль"};
        for (int i = 0; i < tabLabels.length; i++) {
            if (tabLabels[i] != null) {
                tabLabels[i].setText(labels.optString(keys[i], fallbacks[i]));
            }
        }
    }

    private void updateTabStyles() {
        if (tabIcons == null || tabLabels == null) return;
        int active = color(Theme.key_chats_actionMessage, 0xff3390ec);
        int inactive = color(Theme.key_windowBackgroundWhiteGrayText2, 0xff8e8e93);
        for (int i = 0; i < tabIcons.length; i++) {
            if (tabIcons[i] != null) {
                tabIcons[i].setColorFilter(i == selectedTab ? active : inactive);
                tabIcons[i].setAlpha(1f);
                float targetScale = i == selectedTab ? 1.04f : 1f;
                tabIcons[i].animate().scaleX(targetScale).scaleY(targetScale)
                        .setDuration(150).start();
            }
            if (tabLabels[i] != null) {
                tabLabels[i].setTextColor(i == selectedTab ? active : inactive);
                tabLabels[i].setTypeface(Typeface.create("sans-serif-medium",
                        i == selectedTab ? Typeface.BOLD : Typeface.NORMAL));
                tabItems[i].setBackgroundResource(android.R.drawable.list_selector_background);
                tabLabels[i].animate().alpha(i == selectedTab ? 1f : 0.82f)
                        .setDuration(150).start();
            }
        }
    }

    /** Open one of the four persistent root tabs from a secondary PaniGram screen. */
    public void openMainTab(int tab) {
        selectTab(tab, true);
    }

    /** Hide the main tabs while a conversation or a secondary screen is open. */
    public void setBottomNavigationVisible(boolean visible) {
        if (bottomBar != null) {
            bottomBar.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    /** Called after a successful local/server logout from a PaniGram screen. */
    public void requireAuthentication() {
        if (isFinishing()) return;
        authenticated = false;
        if (navigationLayout != null) {
            navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
            navigationLayout = null;
        }
        startAuthentication();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_AUTH_STARTED, authStarted);
        outState.putBoolean(STATE_AUTHENTICATED, authenticated);
        outState.putInt(STATE_SELECTED_TAB, selectedTab);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (authenticated && navigationLayout != null) {
            navigationLayout.onResume();
            org.telegram.messenger.PaniGramRepository.getInstance().refreshAppConfig(this,
                    new org.telegram.messenger.PaniGramRepository.Result<org.json.JSONObject>() {
                        @Override public void onSuccess(org.json.JSONObject value) {
                            applyCachedRemoteLabels();
                        }
                        @Override public void onError(int statusCode, String message) {
                            // Keep the last known-good cached configuration when offline.
                        }
                    });
        }
    }

    @Override
    protected void onPause() {
        if (authenticated && navigationLayout != null) navigationLayout.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (authenticated && navigationLayout != null) {
            if (navigationLayout.getFragmentStack().size() > 1) {
                navigationLayout.onBackPressed();
                BaseFragment current = navigationLayout.getLastFragment();
                setBottomNavigationVisible(current instanceof PaniGramDialogsFragment
                        || current instanceof PaniGramContactsFragment
                        || current instanceof PaniGramSettingsFragment
                        || current instanceof PaniGramProfileFragment);
                return;
            }
        }
        super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_AUTH) {
            if (resultCode == RESULT_OK) {
                showPaniGramRoot();
            } else {
                finish();
            }
            return;
        }
        if (authenticated && navigationLayout != null) {
            BaseFragment fragment = navigationLayout.getLastFragment();
            if (fragment != null) fragment.onActivityResultFragment(requestCode, resultCode, data);
        }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }
}