package server;

import common.Protocol;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Thực hiện lệnh SYSTEM (tắt máy, hủy tắt máy, tắt màn hình) trên Windows. */
public interface SystemActions {
    int SHUTDOWN_DELAY_SECONDS = 15;

    /** @return thông báo tiếng Việt gửi về cho client. */
    String perform(byte action);

    static SystemActions windows() {
        return action -> {
            if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
                return "Máy kia không chạy Windows nên chưa hỗ trợ lệnh này";
            }
            String system32 = System.getenv("SystemRoot") + File.separator + "System32" + File.separator;
            String shutdown = system32 + "shutdown.exe";
            return switch (action) {
                case Protocol.SYSTEM_SHUTDOWN -> run(shutdown, "/s", "/t", String.valueOf(SHUTDOWN_DELAY_SECONDS))
                        ? "Máy tính sẽ tắt sau " + SHUTDOWN_DELAY_SECONDS + " giây"
                        : "Máy tính không nhận lệnh tắt máy";
                case Protocol.SYSTEM_CANCEL_SHUTDOWN -> run(shutdown, "/a")
                        ? "Đã hủy tắt máy"
                        : "Không có lệnh tắt máy nào để hủy";
                case Protocol.SYSTEM_DISPLAY_OFF -> run(
                        system32 + "WindowsPowerShell\\v1.0\\powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                        // WM_SYSCOMMAND (0x112), SC_MONITORPOWER (0xF170), 2 = tắt màn hình
                        "(Add-Type -Name M -Namespace RD -PassThru -MemberDefinition "
                                + "'[DllImport(''user32.dll'')] public static extern bool PostMessage(int h, int m, int w, int l);'"
                                + ")::PostMessage(0xffff, 0x112, 0xF170, 2)")
                        ? "Đã tắt màn hình máy tính"
                        : "Không tắt được màn hình máy tính";
                default -> "Lệnh không được hỗ trợ";
            };
        };
    }

    private static boolean run(String... command) {
        try {
            Process p = new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
