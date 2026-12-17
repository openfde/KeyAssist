package com.fde.keyassist.util;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.Pair;
import android.view.Display;
import android.view.InputWindowHandle;
import android.view.WindowManager;
import android.window.WindowInfosListener;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 实时跟踪目标游戏窗口的位置、尺寸和可见状态。
 *
 * 优先使用 SurfaceFlinger 的 {@link WindowInfosListener}（AID_SYSTEM 直连，无轮询、拖拽/缩放逐帧回调），
 * 异常环境下自动降级到 {@link ActivityTaskManager#getTasks(int)} 定时查询。
 */
public class TargetWindowTracker {

    private static final String TAG = "TargetWindowTracker";

    // 与 frameworks/native/libs/input/android/os/InputConfig.aidl 保持一致
    private static final int INPUT_CONFIG_NO_INPUT_CHANNEL = 1 << 0;
    private static final int INPUT_CONFIG_NOT_VISIBLE = 1 << 1;
    private static final int INPUT_CONFIG_IS_WALLPAPER = 1 << 6;
    private static final int INPUT_CONFIG_TRUSTED_OVERLAY = 1 << 8;

    private static final int MIN_WINDOW_SIZE_PX = 100;
    private static final long FALLBACK_POLL_INTERVAL_MS = 250L;

    public static final class TargetWindowInfo {
        public final String packageName;
        public final Rect bounds;
        public final boolean visible;

        public TargetWindowInfo(@Nullable String packageName, @Nullable Rect bounds, boolean visible) {
            this.packageName = packageName;
            this.bounds = bounds != null ? new Rect(bounds) : null;
            this.visible = visible;
        }
    }

    public interface Listener {
        void onTargetWindowChanged(@Nullable String packageName, @Nullable Rect bounds, boolean visible);
    }

    private final Context appContext;
    private final Set<String> ignoredPackages = new HashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object stateLock = new Object();

    private WindowInfosListener windowInfosListener;
    private Listener listener;
    private boolean tracking = false;
    private boolean fallbackPolling = false;

    private String preferredPackage;
    private String lockedPackage;
    private Rect lastBounds;
    private boolean lastVisible = true;
    private boolean dispatchPending = false;

    private final Runnable dispatchRunnable = new Runnable() {
        @Override
        public void run() {
            final Listener cb;
            final String pkg;
            final Rect boundsCopy;
            final boolean visible;
            synchronized (stateLock) {
                dispatchPending = false;
                if (!tracking || listener == null) {
                    return;
                }
                cb = listener;
                pkg = lockedPackage;
                boundsCopy = lastBounds != null ? new Rect(lastBounds) : null;
                visible = lastVisible;
            }
            cb.onTargetWindowChanged(pkg, boundsCopy, visible);
        }
    };

    private final Runnable fallbackPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!tracking || !fallbackPolling) {
                return;
            }
            TargetWindowInfo info = queryViaActivityTaskManager(
                    lockedPackage != null ? lockedPackage : preferredPackage,
                    lockedPackage != null);
            if (info != null) {
                applyDetectedWindow(info.packageName, info.bounds, info.visible, true);
            }
            mainHandler.postDelayed(this, FALLBACK_POLL_INTERVAL_MS);
        }
    };

    public TargetWindowTracker(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        ignoredPackages.add(appContext.getPackageName());
        ignoredPackages.add("com.android.systemui");
        ignoredPackages.add("android");
        ignoredPackages.add("com.android.launcher3");
        resolveHomePackages();
    }

    private void resolveHomePackages() {
        try {
            PackageManager pm = appContext.getPackageManager();
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> homes = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            if (homes != null) {
                for (ResolveInfo info : homes) {
                    if (info.activityInfo != null && info.activityInfo.packageName != null) {
                        ignoredPackages.add(info.activityInfo.packageName);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "resolveHomePackages failed: " + t);
        }
    }

    /**
     * 立即同步解析当前目标游戏窗口（用于进入编辑、保存方案、点击应用时的即时快照）。
     */
    @Nullable
    public TargetWindowInfo resolveCurrentWindow(@Nullable String preferredPkg) {
        // 如果正在监听且已有目标缓存，直接返回最新快照（若匹配首选包）
        synchronized (stateLock) {
            if (tracking && lastBounds != null && lastVisible
                    && (preferredPkg == null || preferredPkg.equals(lockedPackage))) {
                return new TargetWindowInfo(lockedPackage, lastBounds, true);
            }
        }

        // 优先通过一次临时 WindowInfosListener.register() 拿 SurfaceFlinger 实时屏幕 frame（含标题栏扣除）
        // 注意：当进程内当前没有已注册的 listener 时，register() 的同步返回值可能为空，
        // 首次完整快照会在几毫秒内通过 Binder 线程回调 onWindowInfosChanged，这里短暂等待避免误降级到不含标题栏扣除的 ATM bounds。
        WindowInfosListener probe = null;
        try {
            final CountDownLatch latch = new CountDownLatch(1);
            final AtomicReference<InputWindowHandle[]> asyncHandles = new AtomicReference<>();
            probe = new WindowInfosListener() {
                @Override
                public void onWindowInfosChanged(InputWindowHandle[] windowHandles, DisplayInfo[] displayInfos) {
                    if (windowHandles != null && windowHandles.length > 0) {
                        asyncHandles.compareAndSet(null, windowHandles);
                        latch.countDown();
                    }
                }
            };
            Pair<InputWindowHandle[], WindowInfosListener.DisplayInfo[]> snapshot = probe.register();
            InputWindowHandle[] handles = (snapshot != null && snapshot.first != null && snapshot.first.length > 0)
                    ? snapshot.first : null;
            if (handles == null) {
                latch.await(120, TimeUnit.MILLISECONDS);
                handles = asyncHandles.get();
            }
            if (handles != null && handles.length > 0) {
                TargetWindowInfo info = pickTargetFromHandles(handles, null, preferredPkg);
                if (info != null && info.bounds != null) {
                    Log.i(TAG, "resolveCurrentWindow(WIL): pkg=" + info.packageName + ", bounds=" + info.bounds);
                    return info;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "resolveCurrentWindow via WindowInfosListener failed, fallback to ATM: " + t);
        } finally {
            if (probe != null) {
                try {
                    probe.unregister();
                } catch (Throwable ignored) {
                }
            }
        }

        TargetWindowInfo fallback = queryViaActivityTaskManager(preferredPkg, false);
        Log.i(TAG, "resolveCurrentWindow(ATM fallback): "
                + (fallback != null ? ("pkg=" + fallback.packageName + ", bounds=" + fallback.bounds) : "null"));
        return fallback;
    }

    /**
     * 开始实时跟踪目标窗口。
     */
    public void startTracking(@Nullable String preferredPkg, @NonNull Listener cb) {
        stopTracking();
        synchronized (stateLock) {
            this.preferredPackage = (preferredPkg != null && !preferredPkg.isEmpty()) ? preferredPkg : null;
            this.lockedPackage = null;
            this.lastBounds = null;
            this.lastVisible = true;
            this.listener = cb;
            this.tracking = true;
            this.fallbackPolling = false;
        }

        try {
            WindowInfosListener wil = new WindowInfosListener() {
                @Override
                public void onWindowInfosChanged(InputWindowHandle[] windowHandles, DisplayInfo[] displayInfos) {
                    handleWindowInfos(windowHandles, true);
                }
            };
            Pair<InputWindowHandle[], WindowInfosListener.DisplayInfo[]> initial = wil.register();
            synchronized (stateLock) {
                if (!tracking) {
                    wil.unregister();
                    return;
                }
                this.windowInfosListener = wil;
            }
            if (initial != null && initial.first != null) {
                handleWindowInfos(initial.first, false);
            }
            // 如果 register() 初始快照为空，用 ATM 补一次初始窗口信息
            synchronized (stateLock) {
                if (lastBounds == null) {
                    TargetWindowInfo atmInfo = queryViaActivityTaskManager(this.preferredPackage, false);
                    if (atmInfo != null && atmInfo.bounds != null) {
                        this.lockedPackage = atmInfo.packageName;
                        this.lastBounds = new Rect(atmInfo.bounds);
                        this.lastVisible = atmInfo.visible;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "WindowInfosListener unavailable, switching to ATM polling: " + t);
            synchronized (stateLock) {
                this.fallbackPolling = true;
            }
            TargetWindowInfo initial = queryViaActivityTaskManager(preferredPkg, false);
            if (initial != null) {
                applyDetectedWindow(initial.packageName, initial.bounds, initial.visible, false);
            }
            mainHandler.postDelayed(fallbackPollRunnable, FALLBACK_POLL_INTERVAL_MS);
        }
    }

    public void stopTracking() {
        WindowInfosListener wilToUnregister;
        synchronized (stateLock) {
            tracking = false;
            fallbackPolling = false;
            listener = null;
            preferredPackage = null;
            lockedPackage = null;
            lastBounds = null;
            lastVisible = true;
            dispatchPending = false;
            wilToUnregister = windowInfosListener;
            windowInfosListener = null;
        }
        mainHandler.removeCallbacks(dispatchRunnable);
        mainHandler.removeCallbacks(fallbackPollRunnable);
        if (wilToUnregister != null) {
            try {
                wilToUnregister.unregister();
            } catch (Throwable t) {
                Log.w(TAG, "unregister WindowInfosListener failed: " + t);
            }
        }
    }

    @Nullable
    public Rect getCurrentBounds() {
        synchronized (stateLock) {
            return lastBounds != null ? new Rect(lastBounds) : null;
        }
    }

    @Nullable
    public String getTrackedPackage() {
        synchronized (stateLock) {
            return lockedPackage;
        }
    }

    public boolean isTargetVisible() {
        synchronized (stateLock) {
            return lastVisible;
        }
    }

    private void handleWindowInfos(@Nullable InputWindowHandle[] handles, boolean notify) {
        if (handles == null || handles.length == 0) {
            return;
        }
        final String curLocked;
        final String curPreferred;
        synchronized (stateLock) {
            if (!tracking) {
                return;
            }
            curLocked = lockedPackage;
            curPreferred = preferredPackage;
        }

        TargetWindowInfo picked = pickTargetFromHandles(handles, curLocked, curPreferred);
        if (picked != null) {
            applyDetectedWindow(picked.packageName, picked.bounds, picked.visible, notify);
        } else if (curLocked != null) {
            // 已锁定的目标游戏窗口当前不在屏幕上（最小化或已关闭）
            applyDetectedWindow(curLocked, null, false, notify);
        }
    }

    private void applyDetectedWindow(@Nullable String pkg, @Nullable Rect bounds, boolean visible, boolean notify) {
        boolean changed = false;
        boolean shouldPost = false;
        synchronized (stateLock) {
            if (!tracking) {
                return;
            }
            if (pkg != null && !pkg.equals(lockedPackage)) {
                lockedPackage = pkg;
                changed = true;
            }
            if (bounds != null && WindowCoordinateMapper.isValidRect(bounds)) {
                if (lastBounds == null || !lastBounds.equals(bounds)) {
                    lastBounds = new Rect(bounds);
                    changed = true;
                }
            }
            if (lastVisible != visible) {
                lastVisible = visible;
                changed = true;
            }
            if (notify && changed && !dispatchPending) {
                dispatchPending = true;
                shouldPost = true;
            }
        }
        if (shouldPost) {
            mainHandler.post(dispatchRunnable);
        }
    }

    @Nullable
    private TargetWindowInfo pickTargetFromHandles(@NonNull InputWindowHandle[] handles,
                                                   @Nullable String curLocked,
                                                   @Nullable String curPreferred) {
        // 1. 已锁定目标包名时，优先精确跟踪该包名主窗口
        if (curLocked != null) {
            InputWindowHandle best = findBestHandleForPackage(handles, curLocked);
            return best != null ? new TargetWindowInfo(curLocked, computeContentFrame(handles, best), true) : null;
        }

        // 2. 未锁定时，若方案绑定了首选包名且该包当前在屏幕上，优先锁定它
        if (curPreferred != null) {
            InputWindowHandle best = findBestHandleForPackage(handles, curPreferred);
            if (best != null) {
                return new TargetWindowInfo(curPreferred, computeContentFrame(handles, best), true);
            }
        }

        // 3. 否则选取当前 Z 序最靠前的可见应用主窗口（跳过 KeyAssist / SystemUI / Launcher）
        InputWindowHandle topmostBase = null;
        String topmostBasePkg = null;
        InputWindowHandle topmostAny = null;
        String topmostAnyPkg = null;

        for (InputWindowHandle h : handles) {
            if (!isCandidateAppWindow(h)) {
                continue;
            }
            String pkg = extractPackageName(h);
            if (isIgnoredPackage(pkg)) {
                continue;
            }
            if (topmostAny == null) {
                topmostAny = h;
                topmostAnyPkg = pkg;
            }
            if (h.layoutParamsType == WindowManager.LayoutParams.TYPE_BASE_APPLICATION) {
                topmostBase = h;
                topmostBasePkg = pkg;
                break;
            }
        }

        if (topmostBase != null) {
            // 同包名若有多个 BASE_APPLICATION 窗口，取面积最大的主窗口
            InputWindowHandle best = findBestHandleForPackage(handles, topmostBasePkg);
            if (best != null) {
                return new TargetWindowInfo(topmostBasePkg, computeContentFrame(handles, best), true);
            }
            return new TargetWindowInfo(topmostBasePkg, computeContentFrame(handles, topmostBase), true);
        }
        if (topmostAny != null) {
            return new TargetWindowInfo(topmostAnyPkg, computeContentFrame(handles, topmostAny), true);
        }
        return null;
    }

    /**
     * 计算应用窗口的实际内容区域：在 OpenFDE 自由窗口模式下，系统会在窗口顶部放置
     * "Embedded{Caption of Task=<id>}" 标题栏并由 DecorInsets 消耗其高度（例如 35px），
     * 游戏 SurfaceView 实际从标题栏下方开始渲染；全屏无标题栏时则直接返回完整 frame。
     */
    private Rect computeContentFrame(@NonNull InputWindowHandle[] handles, @NonNull InputWindowHandle appHandle) {
        Rect frame = new Rect(appHandle.frame);
        int taskId = extractTaskId(appHandle);
        if (taskId <= 0) {
            return frame;
        }
        String captionToken = "Caption of Task=" + taskId;
        for (InputWindowHandle h : handles) {
            if (h == null || h.displayId != appHandle.displayId || h.name == null || h.frame == null) {
                continue;
            }
            if (!h.name.contains(captionToken)) {
                continue;
            }
            if (h.alpha <= 0f || (h.inputConfig & INPUT_CONFIG_NOT_VISIBLE) != 0) {
                continue;
            }
            int capHeight = h.frame.height();
            if (capHeight <= 0 || capHeight >= frame.height() / 3) {
                continue;
            }
            boolean alignedTop = Math.abs(h.frame.top - frame.top) <= 4;
            boolean overlapsX = h.frame.left < frame.right && h.frame.right > frame.left;
            if (alignedTop && overlapsX && h.frame.bottom > frame.top && h.frame.bottom < frame.bottom) {
                frame.top = h.frame.bottom;
                break;
            }
        }
        return frame;
    }

    private int extractTaskId(@NonNull InputWindowHandle h) {
        if (h.inputApplicationHandle == null || h.inputApplicationHandle.name == null) {
            return -1;
        }
        String appName = h.inputApplicationHandle.name;
        int idx = appName.lastIndexOf(" t");
        if (idx < 0) {
            return -1;
        }
        int start = idx + 2;
        int end = start;
        while (end < appName.length() && Character.isDigit(appName.charAt(end))) {
            end++;
        }
        if (end <= start) {
            return -1;
        }
        try {
            return Integer.parseInt(appName.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Nullable
    private InputWindowHandle findBestHandleForPackage(@NonNull InputWindowHandle[] handles, @NonNull String targetPkg) {
        InputWindowHandle bestBase = null;
        long bestBaseArea = -1L;
        InputWindowHandle bestAny = null;
        long bestAnyArea = -1L;

        for (InputWindowHandle h : handles) {
            if (!isCandidateAppWindow(h)) {
                continue;
            }
            String pkg = extractPackageName(h);
            if (!targetPkg.equals(pkg)) {
                continue;
            }
            long area = (long) h.frame.width() * h.frame.height();
            if (h.layoutParamsType == WindowManager.LayoutParams.TYPE_BASE_APPLICATION) {
                if (area > bestBaseArea) {
                    bestBaseArea = area;
                    bestBase = h;
                }
            } else if (area > bestAnyArea) {
                bestAnyArea = area;
                bestAny = h;
            }
        }
        return bestBase != null ? bestBase : bestAny;
    }

    private boolean isCandidateAppWindow(@Nullable InputWindowHandle h) {
        if (h == null || h.displayId != Display.DEFAULT_DISPLAY) {
            return false;
        }
        if (h.alpha <= 0f) {
            return false;
        }
        if ((h.inputConfig & (INPUT_CONFIG_NOT_VISIBLE
                | INPUT_CONFIG_IS_WALLPAPER
                | INPUT_CONFIG_NO_INPUT_CHANNEL
                | INPUT_CONFIG_TRUSTED_OVERLAY)) != 0) {
            return false;
        }
        if (h.layoutParamsType != 0
                && (h.layoutParamsType < WindowManager.LayoutParams.FIRST_APPLICATION_WINDOW
                || h.layoutParamsType > WindowManager.LayoutParams.LAST_APPLICATION_WINDOW)) {
            return false;
        }
        if (h.name != null && h.name.startsWith("Embedded{")) {
            return false;
        }
        return h.frame != null
                && h.frame.width() >= MIN_WINDOW_SIZE_PX
                && h.frame.height() >= MIN_WINDOW_SIZE_PX;
    }

    @Nullable
    private String extractPackageName(@NonNull InputWindowHandle h) {
        if (h.packageName != null && !h.packageName.isEmpty()) {
            return h.packageName;
        }
        if (h.name != null) {
            int slash = h.name.indexOf('/');
            if (slash > 0) {
                int space = h.name.lastIndexOf(' ', slash);
                String candidate = h.name.substring(space + 1, slash).trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        if (h.inputApplicationHandle != null && h.inputApplicationHandle.name != null) {
            String appName = h.inputApplicationHandle.name;
            int slash = appName.indexOf('/');
            if (slash > 0) {
                int space = appName.lastIndexOf(' ', slash);
                String candidate = appName.substring(space + 1, slash).trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private boolean isIgnoredPackage(@Nullable String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return true;
        }
        if (ignoredPackages.contains(pkg)) {
            return true;
        }
        return pkg.toLowerCase().contains("launcher");
    }

    @Nullable
    private TargetWindowInfo queryViaActivityTaskManager(@Nullable String preferredPkg, boolean strictPackage) {
        try {
            ActivityTaskManager atm = ActivityTaskManager.getInstance();
            List<ActivityManager.RunningTaskInfo> tasks = atm.getTasks(20);
            if (tasks == null || tasks.isEmpty()) {
                return null;
            }
            ActivityManager.RunningTaskInfo fallbackTop = null;
            Rect fallbackBounds = null;
            for (ActivityManager.RunningTaskInfo task : tasks) {
                if (task == null) {
                    continue;
                }
                ComponentName top = task.topActivity != null ? task.topActivity : task.baseActivity;
                String pkg = top != null ? top.getPackageName() : null;
                if (isIgnoredPackage(pkg)) {
                    continue;
                }
                Rect bounds = atm.getTaskBounds(task.taskId);
                if (!WindowCoordinateMapper.isValidRect(bounds)) {
                    continue;
                }
                boolean visible = isTaskVisible(task);
                if (preferredPkg != null && preferredPkg.equals(pkg)) {
                    return new TargetWindowInfo(pkg, bounds, visible);
                }
                if (fallbackTop == null && visible) {
                    fallbackTop = task;
                    fallbackBounds = bounds;
                }
            }
            if (!strictPackage && fallbackTop != null) {
                ComponentName top = fallbackTop.topActivity != null ? fallbackTop.topActivity : fallbackTop.baseActivity;
                String pkg = top != null ? top.getPackageName() : null;
                return new TargetWindowInfo(pkg, fallbackBounds, isTaskVisible(fallbackTop));
            }
        } catch (Throwable t) {
            Log.w(TAG, "queryViaActivityTaskManager failed: " + t);
        }
        return null;
    }

    private static boolean isTaskVisible(@NonNull ActivityManager.RunningTaskInfo task) {
        try {
            return task.getClass().getField("isVisible").getBoolean(task);
        } catch (Throwable ignored) {
            return true;
        }
    }
}
