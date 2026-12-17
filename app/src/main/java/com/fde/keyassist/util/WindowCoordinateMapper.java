package com.fde.keyassist.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;

import androidx.annotation.Nullable;

import com.fde.keyassist.entity.Plan;

import java.util.Map;

/**
 * 将保存时基于参考窗口 (refRect) 的按键坐标映射到当前实时窗口 (curRect)。
 *
 * 采用连续的宽高线性比例映射：
 * - 移动窗口、等比缩放时 0 误差；
 * - 小窗口与最大化/全屏之间切换（宽高比变化）时，整体连续平滑缩放，
 *   无分区跳变断层，也不会因强行贴边导致左右按钮外飘。
 */
public final class WindowCoordinateMapper {

    private static final float DEFAULT_BASE_REF_HEIGHT = 730f;

    // 预置“王者荣耀”方案录制时的游戏内容区域（原 Task bounds 338 141 1449 871 扣除顶部 35px 标题栏）
    public static final String PRESET_HONOR_PLAN = "王者荣耀";
    public static final String PRESET_HONOR_PACKAGE = "com.tencent.tmgp.sgame";
    public static final Rect PRESET_HONOR_BOUNDS = new Rect(338, 176, 1449, 871);

    private WindowCoordinateMapper() {
    }

    public static void mapPoint(int rawX, int rawY, @Nullable Rect refRect, @Nullable Rect curRect, int[] out) {
        if (!isValidRect(refRect) || !isValidRect(curRect) || refRect.equals(curRect)) {
            out[0] = rawX;
            out[1] = rawY;
            return;
        }

        float rx = (rawX - refRect.left) / (float) refRect.width();
        float ry = (rawY - refRect.top) / (float) refRect.height();

        float mappedX = curRect.left + rx * curRect.width();
        float mappedY = curRect.top + ry * curRect.height();

        out[0] = Math.round(clamp(mappedX, curRect.left, curRect.right - 1));
        out[1] = Math.round(clamp(mappedY, curRect.top, curRect.bottom - 1));
    }

    public static int[] mapPoint(int rawX, int rawY, @Nullable Rect refRect, @Nullable Rect curRect) {
        int[] out = new int[2];
        mapPoint(rawX, rawY, refRect, curRect, out);
        return out;
    }

    /**
     * 按当前窗口尺寸等比缩放方向盘滑动半径，避免窗口变小时摇杆越界或变大时幅度偏小。
     */
    public static float computeSwipeLength(@Nullable Rect refRect, @Nullable Rect curRect, float baseSwipeLength) {
        if (!isValidRect(curRect)) {
            return baseSwipeLength;
        }
        float scale;
        if (isValidRect(refRect)) {
            scale = Math.min((float) curRect.width() / refRect.width(),
                    (float) curRect.height() / refRect.height());
        } else {
            scale = Math.min(curRect.width(), curRect.height()) / DEFAULT_BASE_REF_HEIGHT;
        }
        float maxRadius = Math.min(curRect.width(), curRect.height()) * 0.25f;
        return clamp(baseSwipeLength * scale, 30f, Math.max(30f, maxRadius));
    }

    public static boolean isValidRect(@Nullable Rect rect) {
        return rect != null && rect.width() > 0 && rect.height() > 0;
    }

    /**
     * 解析方案的参考窗口：优先读数据库字段，兼容历史 SharedPreferences 记录及预置王者荣耀方案。
     */
    @Nullable
    public static Rect resolvePlanRefBounds(Context context, @Nullable Plan plan) {
        if (plan == null) {
            return null;
        }
        if (plan.hasRefBounds()) {
            return plan.getRefBounds();
        }
        String planName = plan.getPlanName();
        if (planName != null && context != null) {
            SharedPreferences prefs = context.getSharedPreferences("data", Context.MODE_PRIVATE);
            Map<String, ?> all = prefs.getAll();
            if (all != null) {
                for (Map.Entry<String, ?> entry : all.entrySet()) {
                    if (entry.getKey() != null && entry.getKey().endsWith(planName)
                            && entry.getValue() instanceof String) {
                        Rect parsed = parseBoundsString((String) entry.getValue());
                        if (isValidRect(parsed)) {
                            return parsed;
                        }
                    }
                }
            }
        }
        if (PRESET_HONOR_PLAN.equals(planName)) {
            return new Rect(PRESET_HONOR_BOUNDS);
        }
        return null;
    }

    @Nullable
    public static String resolvePlanTargetPackage(@Nullable Plan plan) {
        if (plan == null) {
            return null;
        }
        if (plan.getTargetPackage() != null && !plan.getTargetPackage().isEmpty()) {
            return plan.getTargetPackage();
        }
        if (PRESET_HONOR_PLAN.equals(plan.getPlanName())) {
            return PRESET_HONOR_PACKAGE;
        }
        return null;
    }

    @Nullable
    public static Rect parseBoundsString(@Nullable String bounds) {
        if (bounds == null || bounds.trim().isEmpty()) {
            return null;
        }
        String[] parts = bounds.trim().split("\\s+");
        if (parts.length < 4) {
            return null;
        }
        try {
            int left = Integer.parseInt(parts[0]);
            int top = Integer.parseInt(parts[1]);
            int right = Integer.parseInt(parts[2]);
            int bottom = Integer.parseInt(parts[3]);
            Rect rect = new Rect(left, top, right, bottom);
            return isValidRect(rect) ? rect : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
