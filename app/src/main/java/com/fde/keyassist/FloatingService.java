package com.fde.keyassist;





import android.Manifest;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.ActivityTaskManager;

import android.app.Service;
import android.app.TaskInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.ParcelableParcel;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewRootImpl;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fde.keyassist.adapter.PlaySpinnerAdapter;
import com.fde.keyassist.dialog.ApplyDialog;
import com.fde.keyassist.dialog.ModifyDialog;
import com.fde.keyassist.entity.AmplifyMappingEntity;
import com.fde.keyassist.entity.DirectMappingEntity;
import com.fde.keyassist.entity.DoubleClickMappingEntity;
import com.fde.keyassist.entity.KeyMappingEntity;
import com.fde.keyassist.entity.Plan;
import com.fde.keyassist.entity.ScaleMappingEntity;
import com.fde.keyassist.event.EventUtils;
import com.fde.keyassist.util.Constant;
import com.fde.keyassist.util.DensityUtil;
import com.fde.keyassist.util.FileUtil;
import com.fde.keyassist.util.PlanSwitcher;
import com.fde.keyassist.util.TargetWindowTracker;
import com.fde.keyassist.util.WindowCoordinateMapper;

import org.litepal.LitePal;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

import java.lang.reflect.Field;
import java.util.ArrayList;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;



public class FloatingService extends Service implements View.OnClickListener,AdapterView.OnItemSelectedListener{

    private static final String TAG = "FlatingService";

    // AppFunction 与悬浮窗在同一个进程内，直接持有实例即可在切换方案时即时刷新界面
    private static FloatingService instance;

    private boolean isMainWindow = false; // 是否显示了主界面
    private View mainView;
    private WindowManager.LayoutParams mainParams;
    private WindowManager mainWindow;
    private boolean isChange = false; // 是否正在修改
    private ModifyDialog modifyDialog;

    private Button key_mapping_hide_save;
    private Button key_mapping_edit_cancel;
    private ImageView key_mapping_tap_click;

    private ApplyDialog applyDialog;
    private Button key_mapping_apply_and_cancel;
    private Boolean isApply = false;

    private Boolean editAndCancal = true;

    private List<KeyMappingEntity> keyMappingEntities;

    // 当前按键命中的映射类型。必须是基本类型并给出默认值，
    // 否则未命中任何映射时 toEventString(eventType) 拆箱会抛 NullPointerException。
    private int eventType = -1;

    private List<DirectMappingEntity> directMappingEntities;

    private List<DoubleClickMappingEntity> doubleClickMappingEntities;

    private List<ScaleMappingEntity> scaleMappingEntities;

    private List<AmplifyMappingEntity> amplifyMappingEntities;

    private View floatView;

    private WindowManager.LayoutParams floatParams;

    private WindowManager floatWindow;

    private Boolean saveAndExit = false; // 保存和退出

    private ImageView key_mapping_direct_click;


    private LinearLayout key_mapping_plan_linear;


    private TextView key_mapping_plan_text;

    public static PopupWindow popupWindow;

    private ImageView dropdown_menu_add;

    private ImageView key_mapping_spinner_down;

    private List<Plan> plans;

    private ImageView key_mapping_double_click;

    private Integer curCount = 1;

    private ImageView key_mapping_scale;

    private ImageView dropdown_menu_export;

    private ImageView key_mapping_open_cursor;

    private Boolean dialogMake = true;

    private ImageView dropdown_menu_import;

    private ImageView key_mapping_amplify;

    private Button key_mapping_exit;

    private Boolean applyClick = true; // 是否可点击
    private Boolean editClick = true; // 编辑可点击
    private Boolean exitClick = true; // 退出可点击

    private ImageView key_mapping_close_dialog;

    private Boolean hide = false;

    // 实时跟踪目标游戏窗口位置/尺寸，驱动浮标与注入坐标自动跟随
    private TargetWindowTracker targetWindowTracker;
    private Rect activePlanRefBounds;
    private Rect activeTargetBounds;
    private boolean activeTargetVisible = true;
    // 游戏从最小化切回前台时，延迟一小段时间再由悬浮球接管键盘焦点，确保游戏先收到 onWindowFocusChanged(true) 恢复渲染
    private static final long REACQUIRE_KEY_FOCUS_DELAY_MS = 350L;
    private final Runnable reacquireKeyFocusRunnable = new Runnable() {
        @Override
        public void run() {
            if (isApply && activeTargetVisible && floatView != null && floatView.isAttachedToWindow()) {
                startListenerKey();
            }
        }
    };

    // 鼠标悬停离开后延迟吸附，避免左键按下瞬间系统先派发 ACTION_HOVER_EXIT 把悬浮球从光标下抽走
    private static final long HOVER_ADSORB_DELAY_MS = 150L;
    private final Handler hoverAdsorbHandler = new Handler(Looper.getMainLooper());
    private boolean isFloatTouching = false;
    private final Runnable hoverAdsorbRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isFloatTouching && floatView != null && floatView.isAttachedToWindow()) {
                Adsorption(floatParams);
            }
        }
    };



    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }


    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        SQLiteDatabase db = LitePal.getDatabase();

        // 导入预设按键，并恢复上次选择的方案（首次启动默认“王者荣耀”）
        FileUtil.league(this);
        Constant.planName = PlanSwitcher.getCurrentPlan(this);
        targetWindowTracker = new TargetWindowTracker(this);

        showFloatView();
        if (floatView == null) {
            // 没有悬浮窗权限时不再初始化悬浮按钮，避免空指针
            return;
        }
        applyDialog = new ApplyDialog(Constant.planName, this);
        int heigh = getScreenHeight(this);
        floatParams.y = heigh - DensityUtil.dip2px(this, 100);
        floatWindow.updateViewLayout(floatView,floatParams);
//        openTaskBar();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && PlanSwitcher.ACTION_SWITCH_PLAN.equals(intent.getAction())) {
            String planName = intent.getStringExtra(PlanSwitcher.EXTRA_PLAN_NAME);
            if (planName != null && !planName.trim().isEmpty()) {
                switchPlan(planName.trim());
            }
        }
        return super.onStartCommand(intent, flags, startId);
    }

    /**
     * 供 AppFunction 调用：如果悬浮窗正在运行，立即把当前方案切换过去。
     *
     * @return true 表示悬浮窗正在运行并已刷新；false 表示悬浮窗未运行，方案已持久化，
     *         下次启动时生效
     */
    public static boolean applyPlanChange(String planName) {
        final FloatingService service = instance;
        if (service == null) {
            return false;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            service.switchPlan(planName);
        } else {
            new Handler(Looper.getMainLooper()).post(() -> service.switchPlan(planName));
        }
        return true;
    }

    /**
     * 切换当前方案并刷新悬浮窗中的显示。调用方必须在主线程。
     */
    private void switchPlan(String planName) {
        if (planName == null || planName.trim().isEmpty()) {
            return;
        }
        planName = planName.trim();
        Constant.planName = planName;

        if (key_mapping_plan_text != null) {
            key_mapping_plan_text.setText(planName);
        }
        closePopupWindow();

        // 正在编辑时放弃未保存的修改，避免继续保存到旧方案
        if (!editAndCancal && modifyDialog != null) {
            modifyDialog.cancel();
            modifyDialog = null;
            isChange = false;
            editAndCancal = true;
            applyClick = true;
            exitClick = true;
            if (key_mapping_edit_cancel != null) {
                key_mapping_edit_cancel.setText(getString(R.string.edit));
            }
            if (key_mapping_hide_save != null) {
                key_mapping_hide_save.setText(getString(R.string.hide));
            }
            if (key_mapping_apply_and_cancel != null) {
                key_mapping_apply_and_cancel.setText(getString(R.string.apply));
                key_mapping_apply_and_cancel.setTextColor(Color.parseColor("#FFFFFF"));
            }
            if (key_mapping_exit != null) {
                key_mapping_exit.setTextColor(Color.parseColor("#FFFFFF"));
            }
            if (key_mapping_tap_click != null) {
                setButtonBack(null);
                setCursorBack(false);
                setDialogBack(false);
            }
        }

        if (applyDialog != null) {
            applyDialog.cancal();
        }
        applyDialog = new ApplyDialog(planName, this);

        // 已经应用配置时，立即换成新方案的按键映射覆盖层
        if (isApply) {
            startTargetWindowTracking(planName);
            if (activeTargetVisible) {
                startListenerKey();
            } else {
                endListenerKey();
            }
            applyDialog.setWindowBounds(activePlanRefBounds, activeTargetBounds);
            applyDialog.setOverlaysVisible(activeTargetVisible);
            keyMappingEntities = applyDialog.applyTapClick();
            directMappingEntities = applyDialog.applyDirect();
            doubleClickMappingEntities = applyDialog.applyDoubleClick();
            scaleMappingEntities = applyDialog.applyScaleClick();
            amplifyMappingEntities = applyDialog.applyAmplifyClick();
            // 已应用状态下始终启用 inject_as_touch（走 EventHub 分 slot），鼠标开关仅控制 click_as_touch
            applyFdeProps(Boolean.TRUE.equals(applyDialog.applyCursor()));
            if (applyDialog.applyDialog()) {
                openTaskBar();
            } else {
                closeTaskbar();
            }
        }
    }

    @Nullable
    private Plan findPlanByName(@Nullable String planName) {
        if (planName == null || planName.isEmpty()) {
            return null;
        }
        List<Plan> list = LitePal.where("planName = ?", planName).find(Plan.class);
        return (list != null && !list.isEmpty()) ? list.get(0) : null;
    }

    private void startTargetWindowTracking(String planName) {
        hoverAdsorbHandler.removeCallbacks(reacquireKeyFocusRunnable);
        Plan plan = findPlanByName(planName);
        activePlanRefBounds = WindowCoordinateMapper.resolvePlanRefBounds(this, plan);
        String preferredPackage = WindowCoordinateMapper.resolvePlanTargetPackage(plan);
        if (targetWindowTracker == null) {
            targetWindowTracker = new TargetWindowTracker(this);
        }
        targetWindowTracker.startTracking(preferredPackage, (pkg, bounds, visible) -> {
            boolean wasVisible = activeTargetVisible;
            if (bounds != null) {
                activeTargetBounds = new Rect(bounds);
            }
            activeTargetVisible = visible;
            if (isApply) {
                if (applyDialog != null) {
                    applyDialog.updateTargetWindow(activePlanRefBounds, activeTargetBounds, activeTargetVisible);
                }
                if (!visible) {
                    // 目标游戏窗口最小化/隐藏时立即释放悬浮球焦点，避免挡住游戏恢复前台时收不到 onWindowFocusChanged(true)
                    hoverAdsorbHandler.removeCallbacks(reacquireKeyFocusRunnable);
                    endListenerKey();
                } else if (!wasVisible) {
                    // 游戏刚恢复前台，等待其完成 onResume + onWindowFocusChanged(true) 唤醒渲染后再接管键盘焦点
                    hoverAdsorbHandler.removeCallbacks(reacquireKeyFocusRunnable);
                    hoverAdsorbHandler.postDelayed(reacquireKeyFocusRunnable, REACQUIRE_KEY_FOCUS_DELAY_MS);
                }
            }
        });
        activeTargetBounds = targetWindowTracker.getCurrentBounds();
        activeTargetVisible = targetWindowTracker.isTargetVisible();
        Log.i(TAG, "startTargetWindowTracking: plan=" + planName
                + ", ref=" + activePlanRefBounds
                + ", targetPkg=" + targetWindowTracker.getTrackedPackage()
                + ", cur=" + activeTargetBounds
                + ", visible=" + activeTargetVisible);
    }

    private void stopTargetWindowTracking() {
        hoverAdsorbHandler.removeCallbacks(reacquireKeyFocusRunnable);
        if (targetWindowTracker != null) {
            targetWindowTracker.stopTracking();
        }
        activeTargetBounds = null;
        activeTargetVisible = true;
    }




    @SuppressLint("ClickableViewAccessibility")
    private void showFloatView() {
        // Android 8.0+ 添加 TYPE_APPLICATION_OVERLAY 窗口需要"显示在其他应用上层"权限，
        // 未授权时 addView 会抛 BadTokenException 导致服务启动失败（进程崩溃）
        if (!Settings.canDrawOverlays(this)) {
            Log.e(TAG, "showFloatView: 缺少悬浮窗权限(SYSTEM_ALERT_WINDOW)，跳过创建悬浮窗");
            return;
        }
        floatView = LayoutInflater.from(this).inflate(R.layout.background_window,null,false);
        floatParams = createFloatLayoutParams();
        int floatSize = DensityUtil.dip2px(this, 50);
        floatWindow = createFloatWindow(floatSize, floatSize, floatView, floatParams);

        dragView(floatView,floatWindow,floatParams,"showKeyMapping");
        hoverShowView(floatView);
//        Adsorption(floatParams);
        onkey();

    }

    public void hoverShowView(View view){
        // 设置 hover 事件监听
        view.setOnHoverListener(new View.OnHoverListener() {
            @Override
            public boolean onHover(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_HOVER_ENTER:
                    case MotionEvent.ACTION_HOVER_MOVE: {
                        hoverAdsorbHandler.removeCallbacks(hoverAdsorbRunnable);
                        int width = getScreenWidth(FloatingService.this);
                        int viewWidth = floatView.getWidth() > 0 ? floatView.getWidth() : DensityUtil.dip2px(FloatingService.this, 50);
                        if (floatParams.x > width - viewWidth) {
                            floatParams.x = width - viewWidth;
                            floatWindow.updateViewLayout(floatView, floatParams);
                        }
                        break;
                    }
                    case MotionEvent.ACTION_HOVER_EXIT:
                        if (!isFloatTouching && event.getButtonState() == 0) {
                            hoverAdsorbHandler.removeCallbacks(hoverAdsorbRunnable);
                            hoverAdsorbHandler.postDelayed(hoverAdsorbRunnable, HOVER_ADSORB_DELAY_MS);
                        }
                        break;
                }
                return true;
            }
        });
    }

    public void startListenerKey() {
        floatParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
//                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_SCALED
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        ;
        // 修改 flags 后必须 updateViewLayout 才会生效，否则键盘监听要等到下次拖动浮标才可用
        floatWindow.updateViewLayout(floatView, floatParams);
//        floatParams.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
//                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
//                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
//                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
//                | View.SYSTEM_UI_FLAG_FULLSCREEN
//                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
//
//        floatWindow.updateViewLayout(floatView,floatParams);




    }
    public void endListenerKey(){
        floatParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
//                | WindowManager.LayoutParams.FLAG_SCALED
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        floatWindow.updateViewLayout(floatView,floatParams);
    }



    public void onkey(){
        floatView.setFocusableInTouchMode(true);
        // 鼠标监听事件

        // 按键事件
        floatView.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View view, int i, KeyEvent keyEvent) {
                if (!activeTargetVisible && keyEvent.getAction() == KeyEvent.ACTION_DOWN) {
                    return false;
                }
                int[] pos = getPosition(i, getKeyValue(keyEvent));
                Log.d(TAG, "onKey():  eventType :" + Constant.toEventString(eventType) + ", i :" + i + ", keyEvent :" + keyEvent + "");
                if(pos[0] != -1 && pos[1]!=-1) {

                    if (eventType == Constant.TAP_CLICK_EVENT) {
                        // 只在按下时触发一次，之前 ACTION_DOWN/ACTION_UP 各触发一次，会导致一次按键点两下
                        if (keyEvent.getAction() == KeyEvent.ACTION_DOWN && keyEvent.getRepeatCount() == 0) {
                            EventUtils.tapClick(pos[0], pos[1]);
                        }
                    } else if (eventType == Constant.DIRECTION_KEY_UP
                            || eventType == Constant.DIRECTION_KEY_LEFT
                            || eventType == Constant.DIRECTION_KEY_DOWN
                            || eventType == Constant.DIRECTION_KEY_RIGHT) {
                        float swipeLength = WindowCoordinateMapper.computeSwipeLength(
                                activePlanRefBounds, activeTargetBounds, 75f);
                        EventUtils.diretClick(floatView, keyEvent, pos[0], pos[1], eventType, swipeLength);
                    }else if (eventType == Constant.DOUBLE_CLICK_EVENT){
                        if(keyEvent.getAction() == KeyEvent.ACTION_DOWN && keyEvent.getRepeatCount() == 0){
                            EventUtils.ClickController.getInstance()
                                    .setClickPosition(pos[0], pos[1]) // 设置点击位置 (x, y)
                                    .startClick(); // 开始持续点击
                        }
                        if(keyEvent.getAction() == KeyEvent.ACTION_UP){
                            EventUtils.ClickController.getInstance().stopClick();
                        }

                    }else if(eventType == Constant.SCALE){
                        if(keyEvent.getAction() == KeyEvent.ACTION_DOWN){
                            Log.d(TAG, "onKey: down:" + keyEvent);
                            EventUtils.ZoomController.getInstance().setCenter(new EventUtils.Pointer(pos[0], pos[1])).
                                    startZoom(keyEvent.getRepeatCount(), true);
                            return true;
                        }
                        if(keyEvent.getAction() == KeyEvent.ACTION_UP){
                            Log.d(TAG, "onKey: up:" + keyEvent);
                            EventUtils.ZoomController.getInstance().stopZoom();
                            return true;
                        }
                    }else if(eventType == Constant.AMPLIFY){
                        if(keyEvent.getAction() == KeyEvent.ACTION_DOWN){
                            Log.d(TAG, "onKey: down:" + keyEvent);
                            EventUtils.ZoomController.getInstance().setCenter(new EventUtils.Pointer(pos[0], pos[1])).
                                    startZoom(keyEvent.getRepeatCount(), false);
                            return true;
                        }
                        if(keyEvent.getAction() == KeyEvent.ACTION_UP){
                            Log.d(TAG, "onKey: up:" + keyEvent);
                            EventUtils.ZoomController.getInstance().stopZoom();
                            return true;
                        }
                    }
                }
                return true;
            }
        });
    }

    /**
     * 将按键事件转换成和 {@link ModifyDialog} 保存时一致的按键文本：
     * 普通按键为显示标签，组合键为 "CTRL+X" / "ALT+X"。
     */
    private static String getKeyValue(KeyEvent event) {
        int label = event.getDisplayLabel();
        if (label == 0) {
            return "";
        }
        String key = String.valueOf((char) label);
        int metaState = event.getMetaState();
        if ((metaState & KeyEvent.META_CTRL_ON) != 0) {
            return "CTRL+" + key;
        }
        if ((metaState & KeyEvent.META_ALT_ON) != 0) {
            return "ALT+" + key;
        }
        return key;
    }

    private static boolean matches(String storedKeyValue, String pressedKeyValue) {
        return storedKeyValue != null && !storedKeyValue.isEmpty() && storedKeyValue.equals(pressedKeyValue);
    }


    // 显示按键映射
    @SuppressLint({"ClickableViewAccessibility", "MissingInflatedId"})
    public void showKeyMapping(){
        if(isMainWindow){
            return;
        }
        DraggableWindowLayout container = new DraggableWindowLayout(this);
        View contentView = LayoutInflater.from(this).inflate(R.layout.key_mapping, container, false);
        container.addView(contentView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mainView = container;
        mainParams = createLayoutParams();
        int screenWidth = getScreenWidth(this);
        int screenHeight = getScreenHeight(this);
        int maxPanelWidth = Math.max(DensityUtil.dip2px(this, 260), screenWidth - DensityUtil.dip2px(this, 24));
        int panelWidth = Math.min(DensityUtil.dip2px(this, 360), maxPanelWidth);
        int maxPanelHeight = Math.max(DensityUtil.dip2px(this, 260), screenHeight - DensityUtil.dip2px(this, 48));
        // 按当前 DPI 测量面板自然高度；高 DPI / 低分辨率下超出屏幕可用高度时启用中间 ScrollView 滚动，避免控件重叠或裁切
        mainView.measure(
                View.MeasureSpec.makeMeasureSpec(panelWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int measuredHeight = mainView.getMeasuredHeight();
        int panelHeight;
        if (measuredHeight > maxPanelHeight) {
            panelHeight = maxPanelHeight;
            contentView.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View controlsScroll = mainView.findViewById(R.id.key_mapping_controls_scroll);
            if (controlsScroll != null && controlsScroll.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) controlsScroll.getLayoutParams();
                lp.height = 0;
                lp.weight = 1f;
                controlsScroll.setLayoutParams(lp);
            }
        } else {
            panelHeight = WindowManager.LayoutParams.WRAP_CONTENT;
        }
        mainWindow = createWindow(panelWidth, panelHeight, mainView, mainParams);
        dragWindowView(mainView,mainWindow,mainParams,"");
//        Button key_mapping_click = mainView.findViewById(R.id.key_mapping_tap_click);
//        key_mapping_hide_save = mainView.findViewById(R.id.key_mapping_hide_save);
        key_mapping_hide_save = mainView.findViewById(R.id.key_mapping_hide_save);
        key_mapping_hide_save.setOnClickListener(this);
        key_mapping_edit_cancel = mainView.findViewById(R.id.key_mapping_edit_cancel);
        key_mapping_edit_cancel.setOnClickListener(this);
        key_mapping_tap_click = mainView.findViewById(R.id.key_mapping_tap_click);
        key_mapping_tap_click.setOnClickListener(this);
        key_mapping_apply_and_cancel = mainView.findViewById(R.id.key_mapping_apply_and_cancel);
        key_mapping_apply_and_cancel.setOnClickListener(this);
        key_mapping_direct_click = mainView.findViewById(R.id.key_mapping_direct_click);
        key_mapping_direct_click.setOnClickListener(this);
        key_mapping_plan_linear = mainView.findViewById(R.id.key_mapping_plan_linear);
        key_mapping_plan_linear.setOnClickListener(this);
        key_mapping_plan_text = mainView.findViewById(R.id.key_mapping_plan_text);
        key_mapping_plan_text.setText(Constant.planName);
//        key_mapping_plan_text.setText("王者荣耀");
        Constant.planName = key_mapping_plan_text.getText().toString();
        key_mapping_spinner_down = mainView.findViewById(R.id.key_mapping_spinner_down);

        key_mapping_double_click = mainView.findViewById(R.id.key_mapping_double_click);
        key_mapping_double_click.setOnClickListener(this);

        key_mapping_open_cursor = mainView.findViewById(R.id.key_mapping_open_cursor);
        key_mapping_open_cursor.setOnClickListener(this);

        key_mapping_scale = mainView.findViewById(R.id.key_mapping_scale);
        key_mapping_scale.setOnClickListener(this);

        key_mapping_amplify = mainView.findViewById(R.id.key_mapping_amplify);
        key_mapping_amplify.setOnClickListener(this);

        key_mapping_exit = mainView.findViewById(R.id.key_mapping_exit);
        key_mapping_exit.setOnClickListener(this);

        key_mapping_close_dialog = mainView.findViewById(R.id.key_mapping_close_dialog);
        key_mapping_close_dialog.setOnClickListener(this);

        isMainWindow = true;



        if(isApply){
            key_mapping_apply_and_cancel.setText(getString(R.string.cancel));
        }

        if(!editClick){
            key_mapping_edit_cancel.setBackgroundResource(R.drawable.key_mapping_cancel_no_click);
        }
        if(!exitClick){
            key_mapping_exit.setTextColor(Color.parseColor("#A9A9A9"));
        }
    }





    // 创建窗口参数
    public WindowManager.LayoutParams createLayoutParams() {


        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;


        if (Build.VERSION.SDK_INT >= 26) {
            params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            params.type = WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;
        }
        params.format = PixelFormat.TRANSLUCENT;
        return params;
    }

    // 创建窗口参数
    public WindowManager.LayoutParams createFloatLayoutParams() {


        WindowManager.LayoutParams params = new WindowManager.LayoutParams();

        params.flags =
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_SCALED
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;


        if (Build.VERSION.SDK_INT >= 26) {
            params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            params.type = WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;
        }
        params.format = PixelFormat.TRANSLUCENT;
        return params;
    }

    // 创建窗口
    public WindowManager createFloatWindow(int width, int height, View view, WindowManager.LayoutParams params){
//        WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        WindowManager windowManager = (WindowManager) this.getSystemService(WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(displayMetrics);
        params.width = width;
        params.height = height;
        params.x = Math.max(0, displayMetrics.widthPixels - width);
        params.y = Math.max(0, displayMetrics.heightPixels - height);
        Log.d(TAG, "createFloatWindow: widthPixels = " + displayMetrics.widthPixels);
        Log.d(TAG, "createFloatWindow: heightPixels = " + displayMetrics.heightPixels);
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.gravity = Gravity.TOP | Gravity.START;
        windowManager.addView(view,params);
        return windowManager;
    }

    // 创建窗口
    public WindowManager createWindow(int width, int height, View view, WindowManager.LayoutParams params){
//        WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        WindowManager windowManager = (WindowManager) this.getSystemService(WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(displayMetrics);
        params.width = width;
        params.height = height;
        int margin = DensityUtil.dip2px(this, 20);
        int resolvedHeight = height > 0 ? height : view.getMeasuredHeight();
        params.x = Math.max(0, displayMetrics.widthPixels - width - margin);
        params.y = Math.max(0, (displayMetrics.heightPixels - resolvedHeight) / 2);
        Log.d(TAG, "createWindow: widthPixels = " + displayMetrics.widthPixels);
        Log.d(TAG, "createWindow: heightPixels = " + displayMetrics.heightPixels);
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.gravity = Gravity.TOP | Gravity.START;
        windowManager.addView(view,params);
        return windowManager;
    }

    public void dragView(View view,WindowManager windowManager,WindowManager.LayoutParams params,String methodName){
        view.setClickable(true);
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        // 拖拽事件
        view.setOnTouchListener(new View.OnTouchListener() {
            private int downX;
            private int downY;
            private int x;
            private int y;
            //是否在移动
            private boolean isMoving;
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isFloatTouching = true;
                        hoverAdsorbHandler.removeCallbacks(hoverAdsorbRunnable);
                        downX = x = (int) event.getRawX();
                        downY = y = (int) event.getRawY();
                        isMoving = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int nowX = (int) event.getRawX();
                        int nowY = (int) event.getRawY();
                        if (!isMoving) {
                            if (Math.abs(nowX - downX) > touchSlop || Math.abs(nowY - downY) > touchSlop) {
                                isMoving = true;
                            } else {
                                return true;
                            }
                        }
                        int moveX = nowX - x;
                        int moveY = nowY - y;
                        if (Math.abs(moveX) > 0 || Math.abs(moveY) > 0) {
                            params.x += moveX;
                            params.y += moveY;
                            windowManager.updateViewLayout(view, params);
                            x = nowX;
                            y = nowY;
                            return true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        isFloatTouching = false;
                        if (!isMoving) {
                            showKeyMapping();
                            return true;
                        }else{
                            //更新View的位置
                            Adsorption(params);
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        isFloatTouching = false;
                        Adsorption(params);
                        break;
                }
                return false;
            }
        });

    }

    public void dragWindowView(View view,WindowManager windowManager,WindowManager.LayoutParams params,String methodName){
        if (view instanceof DraggableWindowLayout) {
            ((DraggableWindowLayout) view).bindWindow(windowManager, params);
            return;
        }
        view.setClickable(true);
        // 拖拽事件
        view.setOnTouchListener(new View.OnTouchListener() {
            private int x;
            private int y;
            //是否在移动
            private boolean isMoving;
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        x = (int) event.getRawX();
                        y = (int) event.getRawY();
                        isMoving = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int nowX = (int) event.getRawX();
                        int nowY = (int) event.getRawY();
                        int moveX = nowX - x;
                        int moveY = nowY - y;
                        if (Math.abs(moveX) > 0 || Math.abs(moveY) > 0) {
                            isMoving = true;
                            params.x += moveX;
                            params.y += moveY;
                            windowManager.updateViewLayout(view, params);
                            x = nowX;
                            y = nowY;
                            return true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!isMoving) {
                            return true;
                        }else{
                            windowManager.updateViewLayout(view, params);
                        }
                        break;
                }
                return false;
            }
        });

    }

    // 包裹配置面板根视图，在父容器层拦截超过 touchSlop 的拖动，使整个窗口任意位置都可按住拖动且不影响子控件点击
    private static class DraggableWindowLayout extends FrameLayout {
        private final int touchSlop;
        private WindowManager windowManager;
        private WindowManager.LayoutParams windowParams;
        private int downX;
        private int downY;
        private int lastX;
        private int lastY;
        private int maxX;
        private int maxY;
        private boolean isDragging;

        DraggableWindowLayout(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        void bindWindow(WindowManager windowManager, WindowManager.LayoutParams params) {
            this.windowManager = windowManager;
            this.windowParams = params;
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            // 防止内部 ScrollView 等子控件禁止父容器拦截，保证窗口任意区域都能拖走
        }

        private void refreshBounds() {
            DisplayMetrics dm = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(dm);
            maxX = Math.max(0, dm.widthPixels - getWidth());
            maxY = Math.max(0, dm.heightPixels - getHeight());
        }

        private void moveWindowBy(int dx, int dy) {
            windowParams.x = Math.max(0, Math.min(windowParams.x + dx, maxX));
            windowParams.y = Math.max(0, Math.min(windowParams.y + dy, maxY));
            if (isAttachedToWindow()) {
                windowManager.updateViewLayout(this, windowParams);
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (windowManager == null || windowParams == null) {
                return false;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = (int) ev.getRawX();
                    downY = lastY = (int) ev.getRawY();
                    isDragging = false;
                    refreshBounds();
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    int nowX = (int) ev.getRawX();
                    int nowY = (int) ev.getRawY();
                    if (!isDragging && (Math.abs(nowX - downX) > touchSlop || Math.abs(nowY - downY) > touchSlop)) {
                        isDragging = true;
                        closePopupWindow();
                        moveWindowBy(nowX - lastX, nowY - lastY);
                        lastX = nowX;
                        lastY = nowY;
                        return true;
                    }
                    return isDragging;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    return false;
            }
            return false;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (windowManager == null || windowParams == null) {
                return super.onTouchEvent(ev);
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = (int) ev.getRawX();
                    downY = lastY = (int) ev.getRawY();
                    isDragging = false;
                    refreshBounds();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int nowX = (int) ev.getRawX();
                    int nowY = (int) ev.getRawY();
                    if (!isDragging) {
                        if (Math.abs(nowX - downX) > touchSlop || Math.abs(nowY - downY) > touchSlop) {
                            isDragging = true;
                            closePopupWindow();
                        } else {
                            return true;
                        }
                    }
                    int moveX = nowX - lastX;
                    int moveY = nowY - lastY;
                    if (moveX != 0 || moveY != 0) {
                        moveWindowBy(moveX, moveY);
                        lastX = nowX;
                        lastY = nowY;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    return true;
            }
            return super.onTouchEvent(ev);
        }
    }


    private int[] mapToActiveWindow(int rawX, int rawY) {
        return WindowCoordinateMapper.mapPoint(rawX, rawY, activePlanRefBounds, activeTargetBounds);
    }

    public int[] getPosition(int keycode,String keyValue){
        int x = -1;
        int y = -1;
        // 每次查询前复位，避免上一次的映射类型残留
        eventType = -1;
        if(keyMappingEntities != null && !keyMappingEntities.isEmpty()){
            Iterator iterator = keyMappingEntities.iterator();
            while(iterator.hasNext()){
                KeyMappingEntity keyMapping = (KeyMappingEntity) iterator.next();
                if(matches(keyMapping.getKeyValue(), keyValue)){
                    x = keyMapping.getX();
                    y = keyMapping.getY();
                    eventType = Constant.TAP_CLICK_EVENT;
                    return mapToActiveWindow(x, y);
                }
            }

        }

        if(doubleClickMappingEntities != null && !doubleClickMappingEntities.isEmpty()){
            Iterator iterator = doubleClickMappingEntities.iterator();
            while(iterator.hasNext()){
                DoubleClickMappingEntity keyMapping = (DoubleClickMappingEntity) iterator.next();
                if(matches(keyMapping.getKeyValue(), keyValue)){
                    x = keyMapping.getX();
                    y = keyMapping.getY();
                    eventType = Constant.DOUBLE_CLICK_EVENT;
                    curCount = keyMapping.getCount();
                    return mapToActiveWindow(x, y);
                }
            }

        }

        if(directMappingEntities != null && !directMappingEntities.isEmpty()){
            Iterator iterator = directMappingEntities.iterator();
            while(iterator.hasNext()){
                DirectMappingEntity directMapping = (DirectMappingEntity) iterator.next();
                if(matches(directMapping.getUpKeyValue(), keyValue)){
                    x = directMapping.getX();
                    y = directMapping.getY();
                    eventType = Constant.DIRECTION_KEY_UP;
                    return mapToActiveWindow(x, y);
                }else if(matches(directMapping.getDownKeyValue(), keyValue)){
                    x = directMapping.getX();
                    y = directMapping.getY();
                    eventType = Constant.DIRECTION_KEY_DOWN;
                    return mapToActiveWindow(x, y);
                }else if(matches(directMapping.getLeftKeyValue(), keyValue)){
                    x = directMapping.getX();
                    y = directMapping.getY();
                    eventType = Constant.DIRECTION_KEY_LEFT;
                    return mapToActiveWindow(x, y);
                }else if(matches(directMapping.getRightKeyValue(), keyValue)){
                    x = directMapping.getX();
                    y = directMapping.getY();
                    eventType = Constant.DIRECTION_KEY_RIGHT;
                    return mapToActiveWindow(x, y);
                }
            }

        }

        if(scaleMappingEntities != null && !scaleMappingEntities.isEmpty()){
            Iterator iterator = scaleMappingEntities.iterator();
            while(iterator.hasNext()){
                ScaleMappingEntity keyMapping = (ScaleMappingEntity) iterator.next();
                if(matches(keyMapping.getKeyValue(), keyValue)){
                    x = keyMapping.getX();
                    y = keyMapping.getY();
                    eventType = Constant.SCALE;
                    return mapToActiveWindow(x, y);
                }
            }
        }

        if(amplifyMappingEntities != null && !amplifyMappingEntities.isEmpty()){
            Iterator iterator = amplifyMappingEntities.iterator();
            while(iterator.hasNext()){
                AmplifyMappingEntity keyMapping = (AmplifyMappingEntity) iterator.next();
                if(matches(keyMapping.getKeyValue(), keyValue)){
                    x = keyMapping.getX();
                    y = keyMapping.getY();
                    eventType = Constant.AMPLIFY;
                    return mapToActiveWindow(x, y);
                }
            }
        }

        return new int[]{-1,-1};
    }


    public void startModify(String planName){
        if(!isChange){
            stopTargetWindowTracking();
            Plan plan = findPlanByName(planName);
            Rect refBounds = WindowCoordinateMapper.resolvePlanRefBounds(this, plan);
            String preferredPackage = WindowCoordinateMapper.resolvePlanTargetPackage(plan);
            TargetWindowTracker.TargetWindowInfo winInfo = targetWindowTracker != null
                    ? targetWindowTracker.resolveCurrentWindow(preferredPackage) : null;
            Rect editBounds = (winInfo != null && WindowCoordinateMapper.isValidRect(winInfo.bounds))
                    ? winInfo.bounds
                    : new Rect(0, 0, getScreenWidth(this), getScreenHeight(this));
            String editPackage = (winInfo != null && winInfo.packageName != null)
                    ? winInfo.packageName : preferredPackage;

            modifyDialog = new ModifyDialog(getApplication(),planName);
            modifyDialog.setWindowContext(refBounds, editBounds, editPackage);
            modifyDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface dialog) {
                }
            });
            modifyDialog.show();
            removeViewSafely(mainWindow, mainView);
            mainWindow.addView(mainView,mainParams);
            isChange = true;
        }
    }

    // 窗口可能已经被移除，直接 removeView 会抛 IllegalArgumentException，这里统一做保护
    private void removeViewSafely(WindowManager windowManager, View view) {
        if (windowManager == null || view == null || !view.isAttachedToWindow()) {
            return;
        }
        try {
            windowManager.removeView(view);
        } catch (IllegalArgumentException | NullPointerException e) {
            Log.w(TAG, "removeViewSafely: " + e);
        }
    }

    public static void closePopupWindow(){
        if(popupWindow !=null){
            popupWindow.dismiss();
        }
    }

    @SuppressLint({"NonConstantResourceId", "MissingInflatedId"})
    @Override
    public void onClick(View view) {
        int id = view.getId();

        if (id == R.id.key_mapping_exit) {
            if (!exitClick) {
                return;
            }
            endListenerKey();
            stopTargetWindowTracking();
            applyDialog.cancal();
            isApply = false;

            key_mapping_apply_and_cancel.setText(getString(R.string.apply));
            resetFdeProps();
            isMainWindow = false;
            removeViewSafely(mainWindow, mainView);
            removeViewSafely(floatWindow, floatView);

            stopSelf();

        } else if (id == R.id.key_mapping_close_dialog) {
            if (!editAndCancal) {
                if (dialogMake) {
                    modifyDialog.setDialogSwitch(true);
                    dialogMake = !dialogMake;
                    setDialogBack(true);
                } else {
                    modifyDialog.setDialogSwitch(false);
                    dialogMake = !dialogMake;
                    setDialogBack(false);
                }
            }

        } else if (id == R.id.key_mapping_open_cursor) {
            if (!editAndCancal && modifyDialog != null) {
                boolean nextState = !Boolean.TRUE.equals(modifyDialog.getCursorSwitch());
                modifyDialog.setCursorSwitch(nextState);
                setCursorBack(nextState);
            }

        } else if (id == R.id.key_mapping_plan_linear) {
            showPlanPopup();

        } else if (id == R.id.key_mapping_tap_click) {
            if (!editAndCancal) {
//            startModify("方案一");
                modifyDialog.setEventType(Constant.TAP_CLICK_EVENT); //单击事件
//            key_mapping_tap_click.setBackground(R.drawable.key_mapping_key_background_click);
//            key_mapping_tap_click.setBackgroundResource(R.drawable.key_mapping_key_background_click);
                setButtonBack(key_mapping_tap_click);
            }

        } else if (id == R.id.key_mapping_direct_click) {
            if (!editAndCancal) {
//            startModify("方案一");
                modifyDialog.setEventType(Constant.DIRECTION_KEY); //单击事件
                setButtonBack(key_mapping_direct_click);
            }

        } else if (id == R.id.key_mapping_double_click) {
            if (!editAndCancal) {
                modifyDialog.setEventType(Constant.DOUBLE_CLICK_EVENT); //单击事件
                setButtonBack(key_mapping_double_click);
            }

        } else if (id == R.id.key_mapping_amplify) {
            if (!editAndCancal) {
                modifyDialog.setEventType(Constant.AMPLIFY);
                setButtonBack(key_mapping_amplify);
            }

        } else if (id == R.id.key_mapping_scale) {
            if (!editAndCancal) {
                modifyDialog.setEventType(Constant.SCALE);
                setButtonBack(key_mapping_scale);
            }

            // 应用和取消
        } else if (id == R.id.key_mapping_apply_and_cancel) {
            // 应用
            if (!isApply && editAndCancal) {
                // 退出和编辑不可使用
                exitClick = false;
                editClick = false;
                key_mapping_edit_cancel.setBackgroundResource(R.drawable.key_mapping_cancel_no_click);
                key_mapping_exit.setBackgroundResource(R.drawable.key_mapping_apply_no_click);

                if (applyDialog != null) {
                    applyDialog.cancal();
                }
                startTargetWindowTracking(Constant.planName);
                if (activeTargetVisible) {
                    startListenerKey();
                } else {
                    endListenerKey();
                }
                applyDialog = new ApplyDialog(Constant.planName, this);
                applyDialog.setWindowBounds(activePlanRefBounds, activeTargetBounds);
                applyDialog.setOverlaysVisible(activeTargetVisible);
                keyMappingEntities = applyDialog.applyTapClick();
                directMappingEntities = applyDialog.applyDirect();
                doubleClickMappingEntities = applyDialog.applyDoubleClick();
                scaleMappingEntities = applyDialog.applyScaleClick();
                amplifyMappingEntities = applyDialog.applyAmplifyClick();
                // 应用映射后始终启用 inject_as_touch（走 EventHub 分 slot），鼠标开关仅控制 click_as_touch
                applyFdeProps(Boolean.TRUE.equals(applyDialog.applyCursor()));
                Boolean dialog = applyDialog.applyDialog();
                if (dialog) {
                    openTaskBar();
                } else {
                    closeTaskbar();
                }
                isApply = true;
                isMainWindow = false;
                key_mapping_apply_and_cancel.setText(getString(R.string.cancel));
                removeViewSafely(mainWindow, mainView);
                Adsorption(floatParams);

                // 取消
            } else {
                if (applyDialog != null) {
                    if (!applyClick) {
                        return;
                    }
                    key_mapping_edit_cancel.setBackgroundResource(R.drawable.key_mapping_cancel);
                    key_mapping_exit.setTextColor(Color.parseColor("#FFFFFF"));
                    exitClick = true;
                    editClick = true;
                    endListenerKey();
                    stopTargetWindowTracking();
                    applyDialog.cancal();
                    isApply = false;
                    key_mapping_apply_and_cancel.setText(getString(R.string.apply));
                    resetFdeProps();
                }
            }

            // 隐藏和保存
        } else if (id == R.id.key_mapping_hide_save) {
            setButtonBack(null);
            setCursorBack(false);
            setDialogBack(false);
            if (!editAndCancal) {
                applyClick = true;
                exitClick = true;
                key_mapping_apply_and_cancel.setTextColor(Color.parseColor("#FFFFFF"));
                key_mapping_exit.setTextColor(Color.parseColor("#FFFFFF"));

                TargetWindowTracker.TargetWindowInfo latest = targetWindowTracker != null
                        ? targetWindowTracker.resolveCurrentWindow(modifyDialog.getTargetPackage()) : null;
                modifyDialog.save(
                        latest != null ? latest.bounds : null,
                        latest != null ? latest.packageName : null);
                key_mapping_edit_cancel.setText(getString(R.string.edit));
                isChange = false;
                editAndCancal = true;
                key_mapping_hide_save.setText(getString(R.string.hide));
                saveTask();

            } else {
//            Adsorption(floatParams);
//            endListenerKey();
                isMainWindow = false;
                removeViewSafely(mainWindow, mainView);
            }

            // 编辑和取消
        } else if (id == R.id.key_mapping_edit_cancel) {
            if (!editClick) {
                return;
            }
            setButtonBack(null);
            setCursorBack(false);
            setDialogBack(false);

            // 编辑
            if (editAndCancal) {
                applyClick = false;
                exitClick = false;
                key_mapping_apply_and_cancel.setTextColor(Color.parseColor("#A9A9A9"));
                key_mapping_exit.setTextColor(Color.parseColor("#A9A9A9"));
                key_mapping_hide_save.setText(getString(R.string.save));
                applyDialog.cancal();
                isApply = false;
                editAndCancal = false;
                key_mapping_apply_and_cancel.setText(getString(R.string.apply));
                endListenerKey();
                key_mapping_edit_cancel.setText(getString(R.string.cancel));
                startModify(Constant.planName);
                modifyDialog.showView(); //单击事件
                setCursorBack(modifyDialog.getCursorSwitch());
                setDialogBack(modifyDialog.getDialogSwitch());
            } else {
                applyClick = true;
                exitClick = true;
                key_mapping_apply_and_cancel.setTextColor(Color.parseColor("#FFFFFF"));
                key_mapping_exit.setTextColor(Color.parseColor("#FFFFFF"));

                key_mapping_hide_save.setText(getString(R.string.hide));
                editAndCancal = true;
                key_mapping_edit_cancel.setText(getString(R.string.edit));
                modifyDialog.cancel();
                isChange = false;
            }
        }
    }



    // 方案下拉列表：同一个 popup 先关闭再展开，导入/新增后复用同一个 adapter 刷新
    private void showPlanPopup() {
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
            return;
        }
        View dropdownView = LayoutInflater.from(this).inflate(R.layout.dropdown_menu, null);
        dropdown_menu_add = dropdownView.findViewById(R.id.dropdown_menu_add);
        dropdown_menu_export = dropdownView.findViewById(R.id.dropdown_menu_export);
        dropdown_menu_import = dropdownView.findViewById(R.id.dropdown_menu_import);
        RecyclerView recyclerView = dropdownView.findViewById(R.id.key_mapping_recyclerview);

        plans = LitePal.findAll(Plan.class);
        if (plans == null) {
            plans = new ArrayList<>();
        }

        PlaySpinnerAdapter adapter = new PlaySpinnerAdapter(plans, key_mapping_plan_text);
        recyclerView.setAdapter(adapter);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        dropdown_menu_export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                List<String> list = new ArrayList<>();
                for (Plan plan : LitePal.findAll(Plan.class)) {
                    list.add(plan.getPlanName());
                }
                FileUtil.exportData(list, getApplication());
                Toast.makeText(getApplication(), getString(R.string.export_success), Toast.LENGTH_SHORT).show();
            }
        });

        dropdown_menu_import.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                FileUtil.importData();
                adapter.setPlans(LitePal.findAll(Plan.class));
            }
        });

        dropdown_menu_add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Plan plan = new Plan();
                plan.setPlanName(getString(R.string.default_plan_name));
                plan.save();
                adapter.setPlans(LitePal.findAll(Plan.class));
            }
        });

        popupWindow = new PopupWindow(dropdownView, key_mapping_plan_linear.getWidth(), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popupWindow.setOutsideTouchable(true); // Dismiss the popup when touching outside
        popupWindow.showAsDropDown(key_mapping_plan_linear, 0, 0, Gravity.NO_GRAVITY);
    }

    @Override
    public void onItemSelected(AdapterView<?> adapterView, View view, int i, long l) {
        String selectedItem = adapterView.getItemAtPosition(i).toString();
        Constant.planName = selectedItem;

    }

    @Override
    public void onNothingSelected(AdapterView<?> adapterView) {

    }

    public void setButtonBack(ImageView imageView){
        key_mapping_tap_click.setBackgroundResource(R.drawable.key_mapping_key_background);
        key_mapping_direct_click.setBackgroundResource(R.drawable.key_mapping_key_background);
        key_mapping_double_click.setBackgroundResource(R.drawable.key_mapping_key_background);
        key_mapping_scale.setBackgroundResource(R.drawable.key_mapping_key_background);
        key_mapping_amplify.setBackgroundResource(R.drawable.key_mapping_key_background);
        if(imageView != null){
            imageView.setBackgroundResource(R.drawable.key_mapping_key_background_click);
        }
    }



    public void setCursorBack(Boolean b){
        if(b){
            key_mapping_open_cursor.setBackgroundResource(R.drawable.key_mapping_key_background_click);
        }else{
            key_mapping_open_cursor.setBackgroundResource(R.drawable.key_mapping_key_background);
        }
    }

    public void setDialogBack(Boolean b){
        if(b){
            key_mapping_close_dialog.setBackgroundResource(R.drawable.key_mapping_key_background_click);
        }else{
            key_mapping_close_dialog.setBackgroundResource(R.drawable.key_mapping_key_background);
        }
    }



    // 属性设置在后台执行，避免 su + waitFor 阻塞主线程造成卡顿/ANR
    private final ExecutorService fdePropsExecutor = Executors.newSingleThreadExecutor();

    /**
     * 统一的 FDE 属性设置入口。
     *
     * fde.* 属于系统属性，普通 App 进程没有写权限，必须借助 su 执行 setprop；
     * 之前 openCursor() 走了 su 而 closeCursor() 没走，结果关闭功能/退出应用时
     * fde.click_as_touch / fde.inject_as_touch 一直停留在 true 状态。
     */
    private void setFdeProps(boolean showWaylandCursor, @Nullable Boolean clickAsTouch, boolean injectAsTouch) {
        try {
        fdePropsExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Process process = null;
                try {
                    process = Runtime.getRuntime().exec("/system/bin/sh");
                    DataOutputStream os = new DataOutputStream(process.getOutputStream());
                    os.writeBytes("su\n");
                    os.writeBytes("/system/bin/setprop fde.show_wayland_cursor " + showWaylandCursor + "\n");
                    if (clickAsTouch != null) {
                        os.writeBytes("/system/bin/setprop fde.click_as_touch " + clickAsTouch + "\n");
                    }
                    os.writeBytes("/system/bin/setprop fde.inject_as_touch " + injectAsTouch + "\n");
                    os.writeBytes("exit\n");
                    os.flush();
                    process.waitFor();
                    Log.i(TAG, "setFdeProps: show_wayland_cursor=" + showWaylandCursor
                            + ", click_as_touch=" + clickAsTouch + ", inject_as_touch=" + injectAsTouch);
                } catch (IOException | InterruptedException e) {
                    e.printStackTrace();
                } finally {
                    if (process != null) {
                        process.destroy();
                    }
                }
            }
        });
        } catch (RejectedExecutionException e) {
            // 服务已销毁时 executor 被 shutdown，此时忽略即可
            Log.w(TAG, "setFdeProps: executor already shut down");
        }
    }

    // 应用映射时的属性：click_as_touch 由鼠标开关控制（默认 true），inject_as_touch 随映射启用固定为 true
    private void applyFdeProps(boolean clickAsTouch) {
        setFdeProps(true, clickAsTouch, true);
    }

    // 取消应用或退出服务时仅复位 inject_as_touch，不把 fde.click_as_touch 改为 false（保持系统默认鼠标模拟触屏）
    private void resetFdeProps() {
        setFdeProps(true, null, false);
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        // 退出/服务被销毁时复位开关，避免鼠标那一路一直停在"注入模式"
        // （注意：被 force-stop 或进程被杀时不会走到这里，属性会在重启后恢复默认值）
        hoverAdsorbHandler.removeCallbacks(hoverAdsorbRunnable);
        isFloatTouching = false;
        stopTargetWindowTracking();
        resetFdeProps();
        removeViewSafely(mainWindow, mainView);
        removeViewSafely(floatWindow, floatView);
        isMainWindow = false;
        fdePropsExecutor.shutdown();
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // 从最近任务里划掉 App 时也把开关复位
        hoverAdsorbHandler.removeCallbacks(hoverAdsorbRunnable);
        isFloatTouching = false;
        stopTargetWindowTracking();
        resetFdeProps();
        removeViewSafely(mainWindow, mainView);
        removeViewSafely(floatWindow, floatView);
        isMainWindow = false;
        super.onTaskRemoved(rootIntent);
    }


    // 吸附
    public void Adsorption(WindowManager.LayoutParams params){
        if (params == null || floatView == null || floatWindow == null) {
            return;
        }
        int width = getScreenWidth(this);
        int height = getScreenHeight(this);
        int iconWidth = floatView.getWidth() > 0 ? floatView.getWidth() : DensityUtil.dip2px(this, 50);
        int iconHeight = floatView.getHeight() > 0 ? floatView.getHeight() : iconWidth;

        // 保证图标始终停留在屏幕内，避免拖出去之后找不回来
        params.y = Math.max(0, Math.min(params.y, height - iconHeight));
        if(params.x > width * 3 / 5){
            // 隐藏图标
            params.flags =params.flags
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            params.x = (int)(width - iconWidth/4) ;
        } else {
            params.x = Math.max(0, Math.min(params.x, width - iconWidth));
        }
        floatWindow.updateViewLayout(floatView, params);
    }


    public int getScreenWidth(Context context) {
        WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(displayMetrics);
        // 注意：getDisplayMetrics().widthPixels 和 getDisplayMetrics().heightPixels
        // 在Android 3.0以上版本中，当屏幕方向改变时，这两个值会互换。
        // 因此，如果你需要固定的宽度和高度（不考虑屏幕方向），你可能需要做一些额外的检查。
        // 这里我们直接获取widthPixels作为屏幕宽度（在横向模式下可能不是）
        return displayMetrics.widthPixels; // 在API 30及以上，建议使用getDisplay().getSize(Point outSize)
    }

    public static int getScreenHeight(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(displayMetrics);
        return displayMetrics.heightPixels; // 和 getScreenWidth 一致，取真实屏幕高度
    }

    // 得到排名第一的活动
    public ActivityManager.RunningTaskInfo getStartInfo(){

        ActivityManager activityManager = (ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.RunningTaskInfo start = null;
        List<ActivityManager.RunningTaskInfo> runningTasks = activityManager.getRunningTasks(50);
        for (ActivityManager.RunningTaskInfo info: runningTasks){
            start = info;
            break;
        }
        return start;
    }

    // 根据活动名获得xml文件
    public File listXml(String packageName,String className){
        File dataDirectory = Environment.getDataDirectory();
        File launchParams = new File(dataDirectory,"system_ce/0/launch_params");
        File[] files = launchParams.listFiles();
        if (files == null) {
            return null;
        }
        for(File file : files){
            Log.d("filename", "listXml: "+file.getName());
            if(file.getName().contains(packageName) && file.getName().contains(className)) {
               return file;
            }
        }
        return null;
    }

    @SuppressLint("BlockedPrivateApi")
    public void resizeTask(){
        ActivityManager.RunningTaskInfo start = getStartInfo();
        if (start == null) {
            return;
        }
        String packageName = "";
        String className = "";
        try {
            // 获取 RunningTaskInfo 类的字段 realActivity
            Field realActivityField = null;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                realActivityField = TaskInfo.class.getDeclaredField("realActivity");
            }
            if (realActivityField == null) {
                return;
            }
            realActivityField.setAccessible(true); // 绕过访问权限控制
            ComponentName realActivity = (ComponentName) realActivityField.get(start);
            if (realActivity != null) {
                packageName = realActivity.getPackageName();
                className = realActivity.getShortClassName();
            } else {
                Log.d("RealActivity", "realActivity is null");
            }
        } catch (NoSuchFieldException | IllegalAccessException e) {
            e.printStackTrace();
        }
        ActivityTaskManager taskManager = (ActivityTaskManager)getSystemService("activity_task");
        SharedPreferences data = getSharedPreferences("data", Context.MODE_PRIVATE);
        String bounds = data.getString(packageName+className+Constant.planName, "");
        if(!bounds.isEmpty()){
            // 1. 使用 split() 方法分割字符串
            String[] parts = bounds.split(" ");
            // 2. 创建一个整数数组来存储转换后的数字
            int[] numbers = new int[parts.length];
            // 3. 遍历字符串数组，将每个部分转换为整数
            try {
                for (int i = 0; i < parts.length; i++) {
                    numbers[i] = Integer.parseInt(parts[i]);
                }
            } catch (NumberFormatException e) {
                Log.w(TAG, "resizeTask: invalid bounds " + bounds);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && numbers.length >= 4) {
                taskManager.resizeTask(start.taskId,new Rect(numbers[0],numbers[1],numbers[2],numbers[3]));
            }
        }


    }
    @SuppressLint("BlockedPrivateApi")
    public void saveTask()  {
        try {
            // 得到排名第一的任务
            ActivityManager.RunningTaskInfo start = getStartInfo();
            String packageName = "";
            String className = "";
            try {
                // 获取 RunningTaskInfo 类的字段 realActivity
                Field realActivityField = null;
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    realActivityField = TaskInfo.class.getDeclaredField("realActivity");
                }
                if (realActivityField != null) {
                    realActivityField.setAccessible(true); // 绕过访问权限控制
                    if (start != null) {
                        ComponentName realActivity = (ComponentName) realActivityField.get(start);
                        if (realActivity != null) {
                            packageName = realActivity.getPackageName();
                            className = realActivity.getShortClassName();
                        } else {
                            Log.d("RealActivity", "realActivity is null");
                        }
                    }
                }
            } catch (NoSuchFieldException | IllegalAccessException e) {
                e.printStackTrace();
            }


            // 包名加类名
            // 获得任务名对应的xml文件
            File file = listXml(packageName,className);
            if(file != null){
                String bounds = getBound(file);
                SharedPreferences.Editor data = getSharedPreferences("data", Context.MODE_PRIVATE).edit();
                data.putString(packageName+className+Constant.planName,bounds);
                data.apply();
            }
        }catch (Exception e){
            e.printStackTrace();
        }

    }

    // 获得文件定位位置
    public String getBound(File file)  {
        String bounds = "";
        StringBuilder contentBuilder = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null) {
                contentBuilder.append(line).append("\n");
            }
            // 1. 创建DocumentBuilderFactory
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // 2. 创建DocumentBuilder
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(new ByteArrayInputStream(contentBuilder.toString().getBytes("UTF-8")));
            // 4. 获取根元素
            Element root = document.getDocumentElement();
            // 5. 获取bounds属性值
            bounds = root.getAttribute("bounds");
        } catch (Exception e) {
            e.printStackTrace();
        }
        return bounds;
    }

    // 关闭任务栏
    public void openTaskBar(){
//        floatParams.flags = floatParams.flags | WindowManager.LayoutParams.FLAG_FULLSCREEN;
//        floatWindow.updateViewLayout(floatView, floatParams);
        if (!(floatView.getParent() instanceof ViewRootImpl)) {
            return;
        }
        ViewRootImpl obj = (ViewRootImpl) floatView.getParent();
        Class c = obj.getClass();
        try{
            Field field = c.getDeclaredField("mWindowAttributes");
            WindowManager.LayoutParams params = (WindowManager.LayoutParams)field.get(obj);
            params.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        }catch (Exception e){
            e.printStackTrace();
        }
        floatWindow.updateViewLayout(floatView,floatParams);
    }


    public void closeTaskbar(){
        if (!(floatView.getParent() instanceof ViewRootImpl)) {
            return;
        }
        ViewRootImpl obj = (ViewRootImpl) floatView.getParent();
        Class c = obj.getClass();
        try{
            Field field = c.getDeclaredField("mWindowAttributes");
            WindowManager.LayoutParams params = (WindowManager.LayoutParams)field.get(obj);
            params.systemUiVisibility =params.systemUiVisibility & ~( View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }catch (Exception e){
            e.printStackTrace();
        }
        floatWindow.updateViewLayout(floatView,floatParams);
    }

}
