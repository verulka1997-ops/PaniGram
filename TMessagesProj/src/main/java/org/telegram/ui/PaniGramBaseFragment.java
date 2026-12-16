/*
 * PaniGram fragment boundary.
 *
 * This class deliberately prevents PaniGram screens from falling back to
 * Telegram's selected account, MTProto connection, or Telegram storage.
 * PaniGram data must be accessed through PaniGramRepository.
 */
package org.telegram.ui;

import android.os.Bundle;

import org.telegram.messenger.AccountInstance;
import org.telegram.ui.ActionBar.BaseFragment;

/**
 * Base class for screens rendered inside Telegram's native fragment navigation
 * while remaining backed exclusively by PaniGram services.
 */
public abstract class PaniGramBaseFragment extends BaseFragment {

    protected PaniGramBaseFragment() {
        this(null);
    }

    protected PaniGramBaseFragment(Bundle args) {
        super(args, false);
    }

    @Override
    public AccountInstance getAccountInstance() {
        throw new IllegalStateException(
                "PaniGram fragments must use PaniGramRepository, not Telegram AccountInstance");
    }
}
