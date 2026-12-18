package com.lenovobook.f4selectcopy;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Non-blocking loopback client for communicating with {@link KeyInjectorDaemon} on 127.0.0.1:45454,
 * plus multi-user aware (`--user <id>`, e.g. User 10 on Googlebook OS Desktop) Wireless Debugging activator.
 */
public final class KeyInjectorClient {

    public interface PingCallback {
        void onResult(boolean active, String info);
    }

    public interface RunCallback {
        void onComplete(boolean handledByDaemon);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static volatile boolean sLastKnownActive = false;
    private static volatile String sLastBackendInfo = "";

    private KeyInjectorClient() {}

    public static boolean isLastKnownActive() {
        return sLastKnownActive;
    }

    public static String getLastBackendInfo() {
        return sLastBackendInfo;
    }

    public static void pingAsync(final PingCallback callback) {
        EXECUTOR.execute(() -> {
            String resp = sendLine(KeyInjectorDaemon.PROTOCOL_TAG + " PING", 200);
            final boolean ok = resp != null && resp.startsWith("PONG");
            final String detail = ok ? resp.substring(4).trim() : "";
            sLastKnownActive = ok;
            sLastBackendInfo = detail;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onResult(ok, detail));
            }
        });
    }

    public static void tryRunMacroAsync(
            final int delayMs,
            final boolean includeAltV,
            final RunCallback callback) {
        EXECUTOR.execute(() -> {
            String cmd = KeyInjectorDaemon.PROTOCOL_TAG
                    + " RUN " + Math.max(0, delayMs)
                    + " " + (includeAltV ? "1" : "0");
            String resp = sendLine(cmd, Math.max(900, delayMs * 4 + 600));
            final boolean ok = resp != null && resp.startsWith("OK");
            sLastKnownActive = ok;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(ok));
            }
        });
    }

    public static void tryRunAltVOnlyAsync(final RunCallback callback) {
        EXECUTOR.execute(() -> {
            String resp = sendLine(KeyInjectorDaemon.PROTOCOL_TAG + " ALTV", 650);
            final boolean ok = resp != null && resp.startsWith("OK");
            sLastKnownActive = ok;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(ok));
            }
        });
    }

    /**
      * Generates the Googlebook OS Multi-User (`--user 10` / current user) Wireless Debugging activation command.
      */
    public static String buildGooglebookActivationCommand(Context ctx) {
        int userId = ShizukuBridge.resolveCurrentAndroidUserId();
        String pkg = ctx.getPackageName();
        String svc = pkg + "/" + F4MacroAccessibilityService.class.getName();
        return "adb shell \"USR=" + userId + "; "
                + "appops set --user \\$USR " + pkg + " ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null; "
                + "CUR=\\$(settings get --user \\$USR secure enabled_accessibility_services); "
                + "case :\\$CUR: in *:" + svc + ":*) ;; *) "
                + "if [ -z \\\"\\$CUR\\\" ] || [ \\\"\\$CUR\\\" = null ]; then NEW=" + svc + "; "
                + "else NEW=\\$CUR:" + svc + "; fi; "
                + "settings put --user \\$USR secure enabled_accessibility_services \\\"\\$NEW\\\"; ;; esac; "
                + "settings put --user \\$USR secure accessibility_enabled 1; "
                + "APK=\\$(pm path --user \\$USR " + pkg + " | head -n1 | cut -d: -f2); "
                + "[ -z \\\"\\$APK\\\" ] && APK=\\$(pm path " + pkg + " | head -n1 | cut -d: -f2); "
                + "CLASSPATH=\\$APK nohup app_process /system/bin " + pkg + ".KeyInjectorDaemon "
                + ">/dev/null 2>&1 & sleep 0.4; echo 'Googlebook F4/F5 OS-Wide Alt+V Key Injector Active!'\"";
    }

    private static String sendLine(String requestLine, int timeoutMs) {
        try (Socket sock = new Socket()) {
            sock.connect(
                    new InetSocketAddress(InetAddress.getByName("127.0.0.1"), KeyInjectorDaemon.PORT),
                    150
            );
            sock.setSoTimeout(timeoutMs);
            BufferedWriter out = new BufferedWriter(
                    new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
            out.write(requestLine + "\n");
            out.flush();
            return in.readLine();
        } catch (Throwable t) {
            return null;
        }
    }
}
