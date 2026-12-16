package winhook;

import client.KeyHook;
import client.WindowsKeyMap;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hook bàn phím mức thấp của Windows (WH_KEYBOARD_LL) bằng Foreign Function API (Java 22+),
 * không cần thư viện ngoài. Khi đang "giữ phím", mọi phím (kể cả Windows, Alt+Tab) bị chặn
 * không cho tới Windows của máy này và được chuyển cho {@link KeyHook.Listener}.
 *
 * Biên dịch riêng với --release 22 (xem build.bat); trên Java cũ hơn class này không nạp được
 * và {@link KeyHook#tryCreate} sẽ trả về null.
 */
public final class WindowsKeyHook implements KeyHook {
    private static final int WH_KEYBOARD_LL = 13;
    private static final int WM_QUIT = 0x12;
    private static final int LLKHF_INJECTED = 0x10;

    private final KeyHook.Listener listener;
    private final LinkedBlockingQueue<int[]> events = new LinkedBlockingQueue<>();
    /** Phím đã bị chặn lúc nhấn: chỉ những phím này mới bị chặn lúc nhả, tránh kẹt phím trên máy này. */
    private final Set<Integer> swallowedDown = ConcurrentHashMap.newKeySet();
    private final CountDownLatch ready = new CountDownLatch(1);
    private final Thread hookThread = new Thread(this::run, "key-hook");
    private final Thread pumpThread = new Thread(this::pump, "key-hook-pump");

    private volatile boolean capturing;
    private volatile boolean installed;
    private volatile int threadId;
    private MethodHandle callNext;
    private MethodHandle postThreadMessage;
    private MemorySegment hook = MemorySegment.NULL;

    public WindowsKeyHook(KeyHook.Listener listener) throws InterruptedException {
        this.listener = listener;
        hookThread.setDaemon(true);
        pumpThread.setDaemon(true);
        pumpThread.start();
        hookThread.start();
        if (!ready.await(5, TimeUnit.SECONDS) || !installed) {
            close();
            throw new IllegalStateException("Không cài được hook bàn phím");
        }
    }

    @Override
    public void setCapturing(boolean on) {
        capturing = on;
        if (!on) swallowedDown.clear();
    }

    @Override
    public void close() {
        capturing = false;
        try {
            if (threadId != 0 && postThreadMessage != null) {
                int ignored = (int) postThreadMessage.invokeExact(threadId, WM_QUIT, 0L, 0L);
            }
        } catch (Throwable ignored) { }
        pumpThread.interrupt();
    }

    /** Luồng cài hook: hook chỉ nhận sự kiện khi luồng cài nó có vòng lặp thông điệp. */
    private void run() {
        try (Arena arena = Arena.ofShared()) {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32.dll", arena);
            SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32.dll", arena);

            MethodHandle setHook = linker.downcallHandle(user32.find("SetWindowsHookExW").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
            callNext = linker.downcallHandle(user32.find("CallNextHookEx").orElseThrow(),
                    FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG));
            MethodHandle unhook = linker.downcallHandle(user32.find("UnhookWindowsHookEx").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS));
            MethodHandle getMessage = linker.downcallHandle(user32.find("GetMessageW").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT));
            postThreadMessage = linker.downcallHandle(user32.find("PostThreadMessageW").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG));
            MethodHandle getThreadId = linker.downcallHandle(kernel32.find("GetCurrentThreadId").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT));
            MethodHandle getModule = linker.downcallHandle(kernel32.find("GetModuleHandleW").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS));

            MethodHandle target = MethodHandles.lookup().findVirtual(WindowsKeyHook.class, "hookProc",
                    MethodType.methodType(long.class, int.class, long.class, long.class)).bindTo(this);
            MemorySegment stub = linker.upcallStub(target,
                    FunctionDescriptor.of(JAVA_LONG, JAVA_INT, JAVA_LONG, JAVA_LONG), arena);

            threadId = (int) getThreadId.invokeExact();
            MemorySegment module = (MemorySegment) getModule.invokeExact(MemorySegment.NULL);
            hook = (MemorySegment) setHook.invokeExact(WH_KEYBOARD_LL, stub, module, 0);
            installed = hook.address() != 0;
            ready.countDown();
            if (!installed) return;

            MemorySegment msg = arena.allocate(64);
            while (((int) getMessage.invokeExact(msg, MemorySegment.NULL, 0, 0)) > 0) {
                // chỉ cần bơm thông điệp để Windows gọi hookProc
            }
            int ignored = (int) unhook.invokeExact(hook);
        } catch (Throwable t) {
            installed = false;
        } finally {
            ready.countDown();
        }
    }

    /** Windows gọi hàm này cho mỗi phím. Phải trả về nhanh và không được ném lỗi. */
    private long hookProc(int nCode, long wParam, long lParam) {
        try {
            if (nCode == 0 && capturing) {
                MemorySegment kb = MemorySegment.ofAddress(lParam).reinterpret(24);
                int vk = kb.get(JAVA_INT, 0);
                int flags = kb.get(JAVA_INT, 8);
                boolean down = wParam == 0x100 || wParam == 0x104; // WM_KEYDOWN, WM_SYSKEYDOWN
                boolean up = wParam == 0x101 || wParam == 0x105;   // WM_KEYUP, WM_SYSKEYUP
                if ((flags & LLKHF_INJECTED) == 0 && (down || up)) {
                    int awt = WindowsKeyMap.fromWindowsVk(vk);
                    if (awt != 0) {
                        if (down) {
                            swallowedDown.add(vk);
                            events.offer(new int[] {awt, 1});
                            return 1;
                        }
                        if (swallowedDown.remove(vk)) {
                            events.offer(new int[] {awt, 0});
                            return 1;
                        }
                    }
                }
            }
            return (long) callNext.invokeExact(hook, nCode, wParam, lParam);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Gửi sự kiện đi ở luồng riêng để hookProc không bị chậm (Windows sẽ gỡ hook nếu quá chậm). */
    private void pump() {
        try {
            while (true) {
                int[] e = events.take();
                listener.onKey(e[0], e[1] == 1);
            }
        } catch (InterruptedException ignored) {
            // đóng
        }
    }
}
