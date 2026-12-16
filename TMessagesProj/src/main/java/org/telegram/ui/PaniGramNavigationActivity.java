package org.telegram.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.ArrayList;

/** PaniGram entry point using Telegram's native fragment navigation container. */
public final class PaniGramNavigationActivity extends Activity {
    private INavigationLayout navigationLayout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        navigationLayout = INavigationLayout.newLayout(this, false);
        navigationLayout.setFragmentStack(new ArrayList<BaseFragment>());
        root.addView((ViewGroup) navigationLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        // The navigation container is intentionally initialized with an empty
        // stack; always restore the PaniGram root screen after process recreation.
        if (navigationLayout.getFragmentStack().isEmpty()) {
            navigationLayout.presentFragment(new PaniGramDialogsFragment());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (navigationLayout != null) navigationLayout.onResume();
    }

    @Override
    protected void onPause() {
        if (navigationLayout != null) navigationLayout.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (navigationLayout != null) {
            org.telegram.ui.ActionBar.BaseFragment last = navigationLayout.getLastFragment();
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
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (navigationLayout != null) {
            org.telegram.ui.ActionBar.BaseFragment fragment = navigationLayout.getLastFragment();
            if (fragment != null) fragment.onActivityResultFragment(requestCode, resultCode, data);
        }
    }
}
