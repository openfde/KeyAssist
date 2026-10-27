package com.fde.keyassist.appfunctions;

import android.app.appfunctions.AppFunctionException;
import android.app.appfunctions.AppFunctionService;
import android.app.appfunctions.ExecuteAppFunctionRequest;
import android.app.appfunctions.ExecuteAppFunctionResponse;
import android.app.appsearch.GenericDocument;
import android.content.pm.SigningInfo;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.util.Log;

import com.fde.keyassist.util.PlanSwitcher;

/**
 * 暴露给系统 AppFunctions（AI 助手/Agent）的函数入口。
 *
 * <p>目前提供一个 {@code switch_plan} 函数，用于把 KeyAssist 的按键映射配置切换到
 * 指定方案；不传参数时默认切换到“王者荣耀”。
 */
public class KeyAssistAppFunctionService extends AppFunctionService {

    private static final String TAG = "KeyAssistAppFunction";

    /** 必须与 assets/app_functions.xml 中的 functionId 保持一致。 */
    public static final String FUNCTION_SWITCH_PLAN = "switch_plan";

    private static final String PARAM_PLAN_NAME = "planName";

    @Override
    public void onExecuteFunction(
            ExecuteAppFunctionRequest request,
            String callingPackage,
            SigningInfo callingPackageSigningInfo,
            CancellationSignal cancellationSignal,
            OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> callback) {
        String functionId = request.getFunctionIdentifier();
        Log.d(TAG, "onExecuteFunction: functionId=" + functionId + ", caller=" + callingPackage);

        if (!FUNCTION_SWITCH_PLAN.equals(functionId)) {
            callback.onError(new AppFunctionException(
                    AppFunctionException.ERROR_FUNCTION_NOT_FOUND,
                    "未知的 AppFunction：" + functionId));
            return;
        }

        if (cancellationSignal != null && cancellationSignal.isCanceled()) {
            callback.onError(new AppFunctionException(
                    AppFunctionException.ERROR_CANCELLED,
                    "AppFunction 执行已取消"));
            return;
        }

        String planName = readPlanName(request);
        PlanSwitcher.SwitchResult result = PlanSwitcher.switchPlan(this, planName);

        if (!result.success) {
            callback.onError(new AppFunctionException(
                    AppFunctionException.ERROR_INVALID_ARGUMENT,
                    result.message));
            return;
        }

        GenericDocument response = new GenericDocument.Builder<>(
                /* namespace= */ "",
                /* id= */ "switch_plan_result",
                /* schemaType= */ "AppFunctionResult")
                .setPropertyBoolean("success", true)
                .setPropertyString("planName", result.planName)
                .setPropertyString("message", result.message)
                .build();

        callback.onResult(new ExecuteAppFunctionResponse(response));
    }

    private String readPlanName(ExecuteAppFunctionRequest request) {
        try {
            GenericDocument parameters = request.getParameters();
            if (parameters != null) {
                String planName = parameters.getPropertyString(PARAM_PLAN_NAME);
                if (planName != null) {
                    return planName;
                }
            }
        } catch (RuntimeException e) {
            // 参数可以被省略；此时使用默认方案。
            Log.d(TAG, "readPlanName: no planName parameter, use default plan");
        }
        return PlanSwitcher.DEFAULT_PLAN_NAME;
    }
}
