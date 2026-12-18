package com.lenovobook.f4selectcopy;

import android.os.Process;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Privileged Googlebook OS (Android 17 Desktop) Hardware Keystroke Injector Daemon (v2.2.0).
 *
 * Dispatches multi-key combinations (`KEYCODE_CTRL_LEFT KEYCODE_A`, `KEYCODE_CTRL_LEFT KEYCODE_C`,
 * and `KEYCODE_ALT_LEFT KEYCODE_V`) primarily via Android's native `/system/bin/cmd input keycombination`
 * Binder command into `system_server`'s InputManagerService — guaranteeing proper focused displayId
 * routing on Googlebook OS Desktop (User 10) and triggering 100% of app windows AND System UI global
 * shortcuts (`Alt+V`).
 */
public final class KeyInjectorDaemon {

    public static final int PORT = 45454;
    public static final String PROTOCOL_TAG = "F4MACRO_V2";
    private static final int INJECT_INPUT_EVENT_MODE_ASYNC = 0;

    private static volatile boolean sRunning = true;
    private static Object sInputManagerInstance;
    private static Method sInjectMethod2Arg;
    private static Method sInjectMethod3Arg;
    private static String sInjectorBackend = "cmd-input-keycombination";

    private KeyInjectorDaemon() {}

    public static void main(String[] args) {
        stopExistingInstanceIfPresent();
        initInputManagerReflection();

        try (ServerSocket server = new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT));
            System.out.println("F4/F5 KeyInjectorDaemon v2.2.0 listening on 127.0.0.1:" + PORT
                    + " (uid=" + Process.myUid() + ", backend=" + sInjectorBackend + ")");

            while (sRunning) {
                try {
                    final Socket client = server.accept();
                    client.setSoTimeout(3000);
                    handleClient(client);
                } catch (Throwable t) {
                    if (!sRunning) break;
                }
            }
        } catch (Throwable fatal) {
            System.err.println("KeyInjectorDaemon failed to bind: " + fatal.getMessage());
            System.exit(1);
        }
    }

    private static void stopExistingInstanceIfPresent() {
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 250);
            sock.setSoTimeout(250);
            BufferedWriter out = new BufferedWriter(
                    new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8));
            out.write(PROTOCOL_TAG + " STOP\n");
            out.flush();
            Thread.sleep(120);
        } catch (Throwable ignored) {
        }
    }

    private static void initInputManagerReflection() {
        String[] candidates = new String[]{
                "android.hardware.input.InputManagerGlobal",
                "android.hardware.input.InputManager"
        };
        for (String className : candidates) {
            try {
                Class<?> clazz = Class.forName(className);
                Method getInstance = clazz.getDeclaredMethod("getInstance");
                getInstance.setAccessible(true);
                Object instance = getInstance.invoke(null);
                if (instance == null) continue;

                try {
                    Method m2 = clazz.getMethod("injectInputEvent", InputEvent.class, int.class);
                    m2.setAccessible(true);
                    sInputManagerInstance = instance;
                    sInjectMethod2Arg = m2;
                    return;
                } catch (NoSuchMethodException ignored) {
                    for (Method m : clazz.getMethods()) {
                        if ("injectInputEvent".equals(m.getName()) && m.getParameterTypes().length == 3) {
                            m.setAccessible(true);
                            sInputManagerInstance = instance;
                            sInjectMethod3Arg = m;
                            return;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void handleClient(Socket client) {
        try (Socket s = client;
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(
                     new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {

            String line = in.readLine();
            if (line == null || !line.startsWith(PROTOCOL_TAG + " ")) {
                out.write("ERR invalid_protocol\n");
                out.flush();
                return;
            }

            String[] parts = line.trim().split("\\s+");
            if (parts.length < 2) {
                out.write("ERR missing_cmd\n");
                out.flush();
                return;
            }

            String cmd = parts[1];
            if ("PING".equals(cmd)) {
                out.write("PONG uid=" + Process.myUid() + " backend=" + sInjectorBackend + "\n");
                out.flush();
            } else if ("STOP".equals(cmd)) {
                sRunning = false;
                out.write("OK stopping\n");
                out.flush();
            } else if ("RUN".equals(cmd)) {
                int delayMs = 40;
                boolean includeAltV = true;
                if (parts.length >= 3) {
                    try {
                        delayMs = Math.max(0, Math.min(500, Integer.parseInt(parts[2])));
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (parts.length >= 4) {
                    includeAltV = "1".equals(parts[3]) || "true".equalsIgnoreCase(parts[3]);
                }

                boolean ok = executeHardwareMacroSequence(delayMs, includeAltV);
                out.write((ok ? "OK " : "ERR ") + sInjectorBackend + "\n");
                out.flush();
            } else if ("ALTV".equals(cmd)) {
                boolean ok = injectModifierCombo(
                        "KEYCODE_ALT_LEFT",
                        KeyEvent.KEYCODE_ALT_LEFT,
                        KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON,
                        "KEYCODE_V",
                        KeyEvent.KEYCODE_V
                );
                out.write((ok ? "OK " : "ERR ") + sInjectorBackend + "\n");
                out.flush();
            } else {
                out.write("ERR unknown_cmd\n");
                out.flush();
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean executeHardwareMacroSequence(int delayMs, boolean includeAltV) {
        int pause = Math.max(25, delayMs);

        // Action 1: Ctrl + A (Select All)
        boolean step1 = injectModifierCombo(
                "KEYCODE_CTRL_LEFT",
                KeyEvent.KEYCODE_CTRL_LEFT,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON,
                "KEYCODE_A",
                KeyEvent.KEYCODE_A
        );
        sleepQuiet(pause);

        // Action 2: Ctrl + C (Copy)
        boolean step2 = injectModifierCombo(
                "KEYCODE_CTRL_LEFT",
                KeyEvent.KEYCODE_CTRL_LEFT,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON,
                "KEYCODE_C",
                KeyEvent.KEYCODE_C
        );

        boolean step3 = true;
        if (includeAltV) {
            // Ensure clipboard write completes before OS-wide Alt+V triggers
            sleepQuiet(Math.max(45, delayMs));
            // Action 3: Alt + V
            step3 = injectModifierCombo(
                    "KEYCODE_ALT_LEFT",
                    KeyEvent.KEYCODE_ALT_LEFT,
                    KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON,
                    "KEYCODE_V",
                    KeyEvent.KEYCODE_V
            );
        }
        return step1 && step2 && step3;
    }

    private static boolean injectModifierCombo(
            String modifierName,
            int modifierKeyCode,
            int modifierMeta,
            String targetKeyName,
            int targetKeyCode) {
        // Primary (proven on Googlebook OS Desktop & System UI): official `cmd input keycombination`
        if (runShellKeyCombination(modifierName, targetKeyName)) {
            return true;
        }

        // Fallback: direct InputManagerGlobal / InputManager reflection
        if (sInputManagerInstance != null && (sInjectMethod2Arg != null || sInjectMethod3Arg != null)) {
            long downTime = SystemClock.uptimeMillis();
            boolean ok1 = injectSingleKeyEvent(
                    downTime, downTime, KeyEvent.ACTION_DOWN, modifierKeyCode, modifierMeta);
            boolean ok2 = injectSingleKeyEvent(
                    downTime, downTime, KeyEvent.ACTION_DOWN, targetKeyCode, modifierMeta);
            sleepQuiet(15);
            long upTime = SystemClock.uptimeMillis();
            boolean ok3 = injectSingleKeyEvent(
                    downTime, upTime, KeyEvent.ACTION_UP, targetKeyCode, modifierMeta);
            boolean ok4 = injectSingleKeyEvent(
                    downTime, upTime + 5, KeyEvent.ACTION_UP, modifierKeyCode, 0);
            return ok1 && ok2 && ok3 && ok4;
        }
        return false;
    }

    private static boolean runShellKeyCombination(String modifierName, String targetKeyName) {
        try {
            java.lang.Process proc = new ProcessBuilder(
                    "/system/bin/cmd",
                    "input",
                    "keycombination",
                    modifierName,
                    targetKeyName
            ).start();
            if (proc.waitFor() == 0) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            java.lang.Process proc = new ProcessBuilder(
                    "/system/bin/input",
                    "keycombination",
                    modifierName,
                    targetKeyName
            ).start();
            return proc.waitFor() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean injectSingleKeyEvent(
            long downTime,
            long eventTime,
            int action,
            int keyCode,
            int metaState) {
        try {
            KeyEvent ev = new KeyEvent(
                    downTime,
                    eventTime,
                    action,
                    keyCode,
                    0,
                    metaState,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    0,
                    InputDevice.SOURCE_KEYBOARD
            );
            Object res;
            if (sInjectMethod2Arg != null) {
                res = sInjectMethod2Arg.invoke(sInputManagerInstance, ev, INJECT_INPUT_EVENT_MODE_ASYNC);
            } else {
                res = sInjectMethod3Arg.invoke(sInputManagerInstance, ev, INJECT_INPUT_EVENT_MODE_ASYNC, -1);
            }
            return !(res instanceof Boolean) || (Boolean) res;
        } catch (Throwable t) {
            return false;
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
