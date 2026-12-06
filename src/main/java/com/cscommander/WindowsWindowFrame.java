package com.cscommander;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import com.sun.jna.ptr.IntByReference;
import javafx.stage.Stage;

/**
 * Restores the standard native Windows overlapped-window frame for the
 * primary JavaFX window. This is intentionally a no-op on other platforms.
 */
final class WindowsWindowFrame {
    private interface User32 extends StdCallLibrary {
        User32 INSTANCE = Native.load("user32", User32.class, W32APIOptions.UNICODE_OPTIONS);

        interface EnumWindowsProc extends StdCallLibrary.StdCallCallback {
            boolean callback(Pointer window, Pointer data);
        }

        boolean EnumWindows(EnumWindowsProc callback, Pointer data);
        int GetWindowThreadProcessId(Pointer window, IntByReference processId);
        boolean IsWindowVisible(Pointer window);
        int GetWindowText(Pointer window, char[] title, int maxCount);
        int GetWindowLong(Pointer window, int index);
        int SetWindowLong(Pointer window, int index, int value);
        boolean SetWindowPos(Pointer window, Pointer insertAfter, int x, int y,
                             int width, int height, int flags);
    }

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
            System.err.println("CsCommander: frame repair called; title='" + stage.getTitle()
                    + "', style=" + stage.getStyle() + ", maximized=" + stage.isMaximized()
                    + ", fullscreen=" + stage.isFullScreen() + ", pid=" + processId);
            Pointer[] match = new Pointer[1];
            int[] processWindows = {0};

            User32.INSTANCE.EnumWindows((window, data) -> {
                IntByReference windowProcessId = new IntByReference();
                User32.INSTANCE.GetWindowThreadProcessId(window, windowProcessId);
                if (windowProcessId.getValue() != processId || !User32.INSTANCE.IsWindowVisible(window)) {
                    return true;
                }
                processWindows[0]++;
                char[] title = new char[512];
                User32.INSTANCE.GetWindowText(window, title, title.length);
                String nativeTitle = new String(title).replace("\u0000", "").trim();
                System.err.println("CsCommander: native window candidate hwnd=" + window
                        + ", title='" + nativeTitle + "'");
                if (stage.getTitle().equals(nativeTitle)) {
                    match[0] = window;
                    return false;
                }
                return true;
            }, Pointer.NULL);

            if (match[0] == null) {
                System.err.println("CsCommander: no matching native window; visible process windows="
                        + processWindows[0] + ". Frame repair skipped.");
                return;
            }

            Pointer hwnd = match[0];
            int style = User32.INSTANCE.GetWindowLong(hwnd, -16);
            int repairedStyle = (style | WS_OVERLAPPEDWINDOW) & ~WS_POPUP;
            int previousStyle = User32.INSTANCE.SetWindowLong(hwnd, -16, repairedStyle);

            int extendedStyle = User32.INSTANCE.GetWindowLong(hwnd, -20);
            int repairedExtendedStyle = (extendedStyle | WS_EX_APPWINDOW) & ~WS_EX_TOOLWINDOW;
            int previousExtendedStyle = User32.INSTANCE.SetWindowLong(hwnd, -20, repairedExtendedStyle);

            int flags = SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER
                    | SWP_NOACTIVATE | SWP_FRAMECHANGED;
            boolean positionUpdated = User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0, flags);
            int finalStyle = User32.INSTANCE.GetWindowLong(hwnd, -16);
            int finalExtendedStyle = User32.INSTANCE.GetWindowLong(hwnd, -20);
            System.err.println("CsCommander: frame repair hwnd=" + hwnd + ", oldStyle=0x"
                    + Integer.toHexString(style) + ", setPreviousStyle=0x"
                    + Integer.toHexString(previousStyle) + ", finalStyle=0x"
                    + Integer.toHexString(finalStyle) + ", oldExStyle=0x"
                    + Integer.toHexString(extendedStyle) + ", setPreviousExStyle=0x"
                    + Integer.toHexString(previousExtendedStyle) + ", finalExStyle=0x"
                    + Integer.toHexString(finalExtendedStyle) + ", SetWindowPos=" + positionUpdated);
        } catch (Throwable ex) {
            // A native frame issue must never prevent the file manager from starting.
            System.err.println("CsCommander: could not restore native Windows frame: " + ex);
        }
    }
}
