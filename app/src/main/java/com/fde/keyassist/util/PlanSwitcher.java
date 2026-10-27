package com.fde.keyassist.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.fde.keyassist.FloatingService;
import com.fde.keyassist.entity.Plan;

import org.litepal.LitePal;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一的配置方案切换入口。
 *
 * <p>AppFunctions 和悬浮窗内的方案下拉框都通过这里修改当前方案，保证
 * {@link Constant#planName}、SharedPreferences 和悬浮窗状态一致。
 */
public final class PlanSwitcher {

    private static final String TAG = "PlanSwitcher";

    public static final String PREFS_NAME = "key_assist_settings";
    public static final String KEY_CURRENT_PLAN = "current_plan";

    public static final String DEFAULT_PLAN_NAME = "王者荣耀";

    /** AppFunction 执行后通知已运行的悬浮窗切换方案。 */
    public static final String ACTION_SWITCH_PLAN = "com.fde.keyassist.action.SWITCH_PLAN";
    public static final String EXTRA_PLAN_NAME = "com.fde.keyassist.extra.PLAN_NAME";

    private PlanSwitcher() {
    }

    /**
     * 返回当前应该使用的方案。首次启动或读取失败时回退到“王者荣耀”。
     */
    public static String getCurrentPlan(Context context) {
        SharedPreferences preferences =
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String planName = preferences.getString(KEY_CURRENT_PLAN, Constant.planName);
        if (planName == null || planName.trim().isEmpty()) {
            planName = DEFAULT_PLAN_NAME;
        }
        return planName;
    }

    /**
     * 记录当前方案。允许传入空字符串，用于删除最后一个方案时清空选择。
     */
    public static void setCurrentPlan(Context context, String planName) {
        String value = planName == null ? "" : planName.trim();
        Constant.planName = value;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CURRENT_PLAN, value)
                .apply();
    }

    /**
     * AppFunctions 调用的切换逻辑：校验方案是否存在，持久化选择，并更新正在运行的悬浮窗。
     *
     * @param requestedPlan 目标方案名；为空时使用默认方案“王者荣耀”
     */
    public static SwitchResult switchPlan(Context context, String requestedPlan) {
        String planName = requestedPlan == null ? "" : requestedPlan.trim();
        if (planName.isEmpty()) {
            planName = DEFAULT_PLAN_NAME;
        }

        try {
            // 确保 LitePal 已初始化；同时保证首次使用时“王者荣耀”预设已导入。
            LitePal.getDatabase();
            FileUtil.league(context);

            List<Plan> plans = LitePal.where("planName = ?", planName).find(Plan.class);
            if (plans == null || plans.isEmpty()) {
                List<String> availablePlans = getPlanNames();
                return new SwitchResult(false, planName, availablePlans,
                        "配置方案“" + planName + "”不存在，可用方案：" + formatPlanNames(availablePlans));
            }

            setCurrentPlan(context, planName);

            boolean appliedToFloatingWindow = FloatingService.applyPlanChange(planName);
            String message = appliedToFloatingWindow
                    ? "已切换配置到“" + planName + "”"
                    : "已保存配置选择“" + planName + "”，悬浮窗未运行，将在启动后生效";

            return new SwitchResult(true, planName, getPlanNames(), message);
        } catch (Exception e) {
            Log.e(TAG, "switchPlan: failed to switch to " + planName, e);
            return new SwitchResult(false, planName, getPlanNames(),
                    "切换配置失败：" + e.getMessage());
        }
    }

    /**
     * 返回数据库中已有的全部方案名。
     */
    public static List<String> getPlanNames() {
        List<String> planNames = new ArrayList<>();
        try {
            List<Plan> plans = LitePal.findAll(Plan.class);
            if (plans != null) {
                for (Plan plan : plans) {
                    String planName = plan.getPlanName();
                    if (planName != null && !planName.isEmpty()) {
                        planNames.add(planName);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getPlanNames: failed to query plans", e);
        }
        return planNames;
    }

    private static String formatPlanNames(List<String> planNames) {
        if (planNames == null || planNames.isEmpty()) {
            return "无";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < planNames.size(); i++) {
            if (i > 0) {
                builder.append("、");
            }
            builder.append(planNames.get(i));
        }
        return builder.toString();
    }

    public static final class SwitchResult {
        public final boolean success;
        public final String planName;
        public final List<String> availablePlans;
        public final String message;

        public SwitchResult(boolean success, String planName, List<String> availablePlans,
                String message) {
            this.success = success;
            this.planName = planName;
            this.availablePlans = availablePlans;
            this.message = message;
        }
    }
}
