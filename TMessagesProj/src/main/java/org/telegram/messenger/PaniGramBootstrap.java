package org.telegram.messenger;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.PaniGramEmulator;
import org.telegram.tgnet.TLRPC;

/**
 * Bridges the independent PaniGram session to Telegram's own account machinery so the original,
 * unmodified Telegram screens can run. The "Telegram user" created here is a local view of the
 * PaniGram account; it never talks to Telegram.
 */
public final class PaniGramBootstrap {
    private PaniGramBootstrap() {}

    /** @return true when a PaniGram session exists and the Telegram account state is ready. */
    public static boolean ensureActivated(android.content.Context context, int account) {
        if (!PaniGramSession.isLoggedIn(context)) {
            return false;
        }
        PaniGramEmulator emulator = PaniGramEmulator.getInstance();
        emulator.refreshActive();
        emulator.bindSession();
        UserConfig config = UserConfig.getInstance(account);
        TLRPC.User self = emulator.buildSelfUser();
        if (!config.isClientActivated() || config.getClientUserId() != self.id) {
            UserConfig.selectedAccount = account;
            config.setCurrentUser(self);
            config.registeredForPush = true;
            config.saveConfig(true);
        }
        PaniGramRepository.getInstance().loadProfile(context.getApplicationContext(),
                new PaniGramRepository.Result<PaniGramModels.Profile>() {
                    @Override
                    public void onSuccess(PaniGramModels.Profile profile) {
                        emulator.setSelfProfile(profile);
                        TLRPC.User updated = emulator.buildSelfUser();
                        config.setCurrentUser(updated);
                        config.saveConfig(true);
                        MessagesController.getInstance(account).putUser(updated, false);
                    }

                    @Override
                    public void onError(int statusCode, String message) {}
                });
        ConnectionsManager.getInstance(account).checkConnection();
        emulator.startPolling(account);
        return true;
    }

    /** Local logout: forget the Telegram-shaped view of the account. */
    public static void deactivate(int account) {
        PaniGramEmulator.getInstance().stopPolling();
        PaniGramEmulator.getInstance().refreshActive();
    }
}
