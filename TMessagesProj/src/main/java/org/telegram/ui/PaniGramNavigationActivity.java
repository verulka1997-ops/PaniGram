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

    private INavigationLayout navigationLayout;
    private boolean authStarted;
    private boolean authenticated;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        setContentView(root);

        if (savedInstanceState != null) {
            authStarted = savedInstanceState.getBoolean(STATE_AUTH_STARTED, false);
        }
        // Never expose chat/profile screens based only on a locally cached token.
        // PaniGramAuthActivity validates the bearer session against the server.
        if (savedInstanceState == null || !authStarted) {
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
        FrameLayout root = (FrameLayout) findViewById(android.R.id.content)
                .getRootView().findViewById(android.R.id.content);
        if (root == null) {
            finish();
            return;
        }
        navigationLayout = INavigationLayout.newLayout(this, false);
        navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
        root.removeAllViews();
        root.addView((ViewGroup) navigationLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        navigationLayout.presentFragment(new PaniGramDialogsFragment());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_AUTH_STARTED, authStarted);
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
