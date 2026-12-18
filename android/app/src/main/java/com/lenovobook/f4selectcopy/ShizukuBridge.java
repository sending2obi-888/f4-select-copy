package com.lenovobook.f4selectcopy;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuApplication;
import moe.shizuku.server.IShizukuService;

/**
 * Built-in Zero-Dependency Shizuku Privileged Input Bridge for Lenovo Googlebook OS.
 *
 * When Shizuku is running on the Googlebook, this bridge connects automatically (1-tap permission prompt,
 * zero Terminal commands required!) and executes official Android `cmd input keycombination`:
 *   - KEYCODE_CTRL_LEFT KEYCODE_A
 *   - KEYCODE_CTRL_LEFT KEYCODE_C
 *   - KEYCODE_ALT_LEFT  KEYCODE_V
 * directly through `system_server`'s InputManagerService (`uid 2000`), triggering 100% of app windows
 * AND Googlebook OS System UI global `Alt+V` shortcuts.
 */
public final class ShizukuBridge {

    public static final String SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api";
    public static final String SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23";

    private static final int SERVER_API_VERSION = 13;
    private static final String ATTACH_PACKAGE_NAME = "shizuku:attach-package-name";
    private static final String ATTACH_API_VERSION = "shizuku:attach-api-version";
    private static final String BIND_SERVER_UID = "shizuku:attach-reply-uid";
    private static final String BIND_SERVER_VERSION = "shizuku:attach-reply-version";
    private static final String BIND_PERMISSION_GRANTED = "shizuku:attach-reply-permission-granted";
    private static final String REQUEST_PERM_ALLOWED = "shizuku:request-permission-reply-allowed";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile IBinder sBinder;
    private static volatile IShizukuService sService;
    private static volatile Context sAppContext;
    private static volatile int sServerUid = -1;
    private static volatile int sServerVersion = -1;
    private static volatile boolean sPermissionGranted = false;

    private static final IShizukuApplication SHIZUKU_APP = new IShizukuApplication.Stub() {
        @Override
        public void bindApplication(Bundle data) {
            if (data != null) {
                sServerUid = data.getInt(BIND_SERVER_UID, -1);
                sServerVersion = data.getInt(BIND_SERVER_VERSION, -1);
                sPermissionGranted = data.getBoolean(BIND_PERMISSION_GRANTED, false);
            }
            if (!sPermissionGranted) {
                refreshPermissionFlag();
            }
            final Context ctx = sAppContext;
            if (ctx != null) {
                if (sPermissionGranted) {
                    autoBootstrapSystemAccessAsync(ctx);
                }
                MacroPrefs.notifyStateUpdated(ctx);
            }
        }

        @Override
        public void dispatchRequestPermissionResult(int requestCode, Bundle data) {
            boolean allowed = data != null && data.getBoolean(REQUEST_PERM_ALLOWED, false);
            sPermissionGranted = allowed;
            if (!allowed) {
                refreshPermissionFlag();
            }
            final Context ctx = sAppContext;
            if (ctx != null) {
                if (sPermissionGranted) {
                    autoBootstrapSystemAccessAsync(ctx);
                }
                MacroPrefs.notifyStateUpdated(ctx);
            }
        }

        @Override
        public void showPermissionConfirmation(
                int requestUid,
                int requestPid,
                String requestPackageName,
                int requestCode) {
            // Manager-only callback
        }
    };

    private static final IBinder.DeathRecipient DEATH_RECIPIENT = () -> {
        sBinder = null;
        sService = null;
        sPermissionGranted = false;
        if (sAppContext != null) {
            MacroPrefs.notifyStateUpdated(sAppContext);
        }
    };

    private ShizukuBridge() {}

    public static IBinder getBinder() {
        return sBinder;
    }

    public static boolean isShizukuInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_MANAGER_PACKAGE, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isBinderAlive() {
        IBinder b = sBinder;
        return b != null && b.pingBinder() && sService != null;
    }

    public static boolean isReadyAndAuthorized() {
        if (!isBinderAlive()) return false;
        if (sPermissionGranted) return true;
        return refreshPermissionFlag();
    }

    public static int getServerUid() {
        return sServerUid;
    }

    public static boolean openShizukuManagerApp(Context ctx) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(SHIZUKU_MANAGER_PACKAGE);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void onBinderReceived(IBinder newBinder, Context context) {
        if (context != null) {
            sAppContext = context.getApplicationContext();
        }
        if (newBinder == null || newBinder == sBinder) {
            return;
        }
        try {
            if (sBinder != null) {
                sBinder.unlinkToDeath(DEATH_RECIPIENT, 0);
            }
        } catch (Throwable ignored) {
        }

        sBinder = newBinder;
        sService = IShizukuService.Stub.asInterface(newBinder);
        try {
            newBinder.linkToDeath(DEATH_RECIPIENT, 0);
        } catch (Throwable ignored) {
        }

        String pkg = sAppContext != null ? sAppContext.getPackageName() : "com.lenovobook.f4selectcopy";
        boolean attached = false;
        try {
            Bundle args = new Bundle();
            args.putInt(ATTACH_API_VERSION, SERVER_API_VERSION);
            args.putString(ATTACH_PACKAGE_NAME, pkg);
            sService.attachApplication(SHIZUKU_APP, args);
            attached = true;
        } catch (Throwable ignored) {
        }

        if (!attached) {
            // Fallback for Shizuku v11 signature
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken("moe.shizuku.server.IShizukuService");
                data.writeStrongBinder(SHIZUKU_APP.asBinder());
                data.writeString(pkg);
                newBinder.transact(14, data, reply, 0);
                reply.readException();
            } catch (Throwable ignored) {
            } finally {
                reply.recycle();
                data.recycle();
            }
        }

        refreshPermissionFlag();
        if (sAppContext != null) {
            if (sPermissionGranted) {
                autoBootstrapSystemAccessAsync(sAppContext);
            }
            MacroPrefs.notifyStateUpdated(sAppContext);
        }
    }

    public static boolean refreshPermissionFlag() {
        IShizukuService svc = sService;
        if (svc == null) return false;
        try {
            if (svc.checkSelfPermission()) {
                sPermissionGranted = true;
                return true;
            }
        } catch (Throwable ignored) {
        }
        Context ctx = sAppContext;
        if (ctx != null) {
            try {
                if (ctx.checkSelfPermission(SHIZUKU_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
                    sPermissionGranted = true;
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return sPermissionGranted;
    }

    public static boolean requestPermission(int requestCode) {
        IShizukuService svc = sService;
        if (svc == null || !isBinderAlive()) return false;
        try {
            if (refreshPermissionFlag()) {
                if (sAppContext != null) {
                    autoBootstrapSystemAccessAsync(sAppContext);
                    MacroPrefs.notifyStateUpdated(sAppContext);
                }
                return true;
            }
            svc.requestPermission(requestCode);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static int resolveCurrentAndroidUserId() {
        // Process.myUid() / 100000 yields the exact Android multi-user ID (e.g., 10 on Googlebook OS Desktop!)
        return Process.myUid() / 100000;
    }

    /**
     * Automatically unlocks Restricted Settings & enables F4MacroAccessibilityService for the active
     * Googlebook OS user (e.g., user 10) as soon as Shizuku permission is granted!
     */
    public static void autoBootstrapSystemAccessAsync(final Context ctx) {
        if (!isReadyAndAuthorized() || ctx == null) return;
        EXECUTOR.execute(() -> {
            try {
                int userId = resolveCurrentAndroidUserId();
                String pkg = ctx.getPackageName();
                String svc = pkg + "/" + F4MacroAccessibilityService.class.getName();
                String script = "appops set --user " + userId + " " + pkg + " ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null; "
                        + "CUR=$(settings get --user " + userId + " secure enabled_accessibility_services); "
                        + "case :$CUR: in *:" + svc + ":*) ;; *) "
                        + "if [ -z \"$CUR\" ] || [ \"$CUR\" = null ]; then NEW=" + svc + "; "
                        + "else NEW=$CUR:" + svc + "; fi; "
                        + "settings put --user " + userId + " secure enabled_accessibility_services \"$NEW\"; ;; esac; "
                        + "settings put --user " + userId + " secure accessibility_enabled 1";
                execShizukuProcess(new String[]{"/system/bin/sh", "-c", script});
                MAIN_HANDLER.post(() -> MacroPrefs.notifyStateUpdated(ctx));
            } catch (Throwable ignored) {
            }
        });
    }

    public static void tryRunAltVAsync(final KeyInjectorClient.RunCallback callback) {
        if (!isReadyAndAuthorized()) {
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(false));
            }
            return;
        }
        EXECUTOR.execute(() -> {
            final boolean ok = runKeyCombination("KEYCODE_ALT_LEFT", "KEYCODE_V");
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(ok));
            }
        });
    }

    public static void tryRunFullMacroAsync(
            final int delayMs,
            final boolean includeAltV,
            final KeyInjectorClient.RunCallback callback) {
        if (!isReadyAndAuthorized()) {
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(false));
            }
            return;
        }
        EXECUTOR.execute(() -> {
            int stepPause = Math.max(25, delayMs);
            boolean ok1 = runKeyCombination("KEYCODE_CTRL_LEFT", "KEYCODE_A");
            sleepQuiet(stepPause);
            boolean ok2 = runKeyCombination("KEYCODE_CTRL_LEFT", "KEYCODE_C");
            boolean ok3 = true;
            if (includeAltV) {
                // Ensure clipboard write settles before firing OS-wide Alt+V
                sleepQuiet(Math.max(45, delayMs));
                ok3 = runKeyCombination("KEYCODE_ALT_LEFT", "KEYCODE_V");
            }
            final boolean allOk = ok1 && ok2 && ok3;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(allOk));
            }
        });
    }

    private static boolean runKeyCombination(String modifierName, String keyName) {
        // Primary: Fast native C++ `/system/bin/cmd input keycombination` Binder call into system_server
        if (execShizukuProcess(new String[]{"/system/bin/cmd", "input", "keycombination", modifierName, keyName})) {
            return true;
        }
        // Fallback: `/system/bin/input keycombination`
        return execShizukuProcess(new String[]{"/system/bin/input", "keycombination", modifierName, keyName});
    }

    private static boolean execShizukuProcess(String[] cmd) {
        IShizukuService svc = sService;
        if (svc == null) return false;
        IRemoteProcess proc = null;
        try {
            proc = svc.newProcess(cmd, null, null);
            if (proc == null) return false;
            int code = proc.waitFor();
            return code == 0;
        } catch (Throwable t) {
            return false;
        } finally {
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void sleepQuiet(int ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
