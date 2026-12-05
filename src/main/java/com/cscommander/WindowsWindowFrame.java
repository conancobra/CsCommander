package com.cscommander;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import javafx.stage.Stage;

/**
 * Restores the standard native Windows overlapped-window frame for the
 * primary JavaFX window. This is intentionally a no-op on other platforms.
 */
final class WindowsWindowFrame {
    private static final int WS_OVERLAPPEDWINDOW = 0x00CF0000;
    private static final int WS_POPUP = 0x80000000;
    private static final int WS_EX_TOOLWINDOW = 0x00000080;
    private static final int WS_EX_APPWINDOW = 0x00040000;
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_NOACTIVATE = 0x0010;
    private static final int SWP_FRAMECHANGED = 0x0020;

    private WindowsWindowFrame() {
    }

    static void restore(Stage stage) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
            return;
        }

        try {
            int processId = (int) ProcessHandle.current().pid();
            HWND[] match = new HWND[1];

            User32.INSTANCE.EnumWindows((window, data) -> {
                IntByReference windowProcessId = new IntByReference();
                User32.INSTANCE.GetWindowThreadProcessId(window, windowProcessId);
                if (windowProcessId.getValue() != processId || !User32.INSTANCE.IsWindowVisible(window)) {
                    return true;
                }

                char[] title = new char[512];
                User32.INSTANCE.GetWindowText(window, title, title.length);
                if (stage.getTitle().equals(new String(title).trim())) {
                    match[0] = window;
                    return false;
                }
                return true;
            }, Pointer.NULL);

            if (match[0] == null) {
                System.err.println("CsCommander: native Windows window not found; frame repair skipped.");
                return;
            }

            HWND hwnd = match[0];
            int style = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE);
            int repairedStyle = (style | WS_OVERLAPPEDWINDOW) & ~WS_POPUP;
            User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_STYLE, repairedStyle);

            int extendedStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
            int repairedExtendedStyle = (extendedStyle | WS_EX_APPWINDOW) & ~WS_EX_TOOLWINDOW;
            User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, repairedExtendedStyle);

            int flags = SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER
                    | SWP_NOACTIVATE | SWP_FRAMECHANGED;
            User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0, flags);
        } catch (Throwable ex) {
            // A native frame issue must never prevent the file manager from starting.
            System.err.println("CsCommander: could not restore native Windows frame: " + ex);
        }
    }
}
