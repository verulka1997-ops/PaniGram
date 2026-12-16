package org.telegram.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.ArrayList;

/**
 * Independent PaniGram host. Authentication is always validated by the
 * PaniGram service before any authenticated screen is created.
 */
public final class PaniGramNavigationActivity extends Activity {
    private static final int REQUEST_AUTH = 8101;
    private static final String STATE_AUTH_STARTED = "panigram_auth_started";
    private static final String STATE_AUTHENTICATED = "panigram_authenticated";

    private INavigationLayout navigationLayout;
    private FrameLayout rootView;
    private boolean authStarted;
    private boolean authenticated;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        rootView = new FrameLayout(this);
        setContentView(rootView);

        if (savedInstanceState != null) {
            authStarted = savedInstanceState.getBoolean(STATE_AUTH_STARTED, false);
            authenticated = savedInstanceState.getBoolean(STATE_AUTHENTICATED, false);
        }
        // When the authenticated host is recreated (for example after rotation or
        // process restoration), rebuild it only after the server validates the session.
        // If the auth Activity itself is being restored, let Android restore that child.
        if (authenticated) {
            startAuthentication();
        } else if (savedInstanceState == null || !authStarted) {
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
        navigationLayout = INavigationLayout.newLayout(this, false);
        navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
        rootView.removeAllViews();
        rootView.addView((ViewGroup) navigationLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        navigationLayout.presentFragment(new PaniGramDialogsFragment());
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
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (authenticated && navigationLayout != null) navigationLayout.onResume();
    }

    @Override
    protected void onPause() {
        if (authenticated && navigationLayout != null) navigationLayout.onPause();
        super.onPause();
    }

    @Override
    protected void onBackPressed() {
        if (authenticated && navigationLayout != null) {
            BaseFragment last = navigationLayout.getLastFragment();
            if (last instanceof PaniGramDialogsFragment
                    && ((PaniGramDialogsFragment) last).closeDrawerIfOpen()) return;
            if (navigationLayout.getFragmentStack().size() > 1) {
                navigationLayout.onBackPressed();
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
}
