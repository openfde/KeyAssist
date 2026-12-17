package com.fde.keyassist.dialog;

import static android.content.Context.WINDOW_SERVICE;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fde.keyassist.FloatingService;
import com.fde.keyassist.R;
import com.fde.keyassist.entity.AmplifyMappingEntity;
import com.fde.keyassist.entity.CursorEntity;
import com.fde.keyassist.entity.DialogEntity;
import com.fde.keyassist.entity.DirectMappingEntity;
import com.fde.keyassist.entity.DoubleClickMappingEntity;
import com.fde.keyassist.entity.KeyMappingEntity;
import com.fde.keyassist.entity.Plan;
import com.fde.keyassist.entity.ScaleMappingEntity;
import com.fde.keyassist.util.Constant;
import com.fde.keyassist.util.DensityUtil;
import com.fde.keyassist.util.WindowCoordinateMapper;


import org.litepal.LitePal;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;


public class ModifyDialog extends BaseServiceDialog implements View.OnClickListener {

    // 按键
    private List<KeyMappingEntity> keyMappingEntities = new ArrayList<>();


    private Integer eventType = Constant.TAP_CLICK_EVENT;

    private Boolean cursorSwitch = true;
    private Boolean dialogSwitch = false;

    private TextView curText;
    private TextView lastText;
//    private TextView curHintText;

    private View curView;

    private String planName;

    private Boolean scale;



    private List<View> tapView = new ArrayList<>();
    private List<View> allView = new ArrayList<>();
    private List<View> directView = new ArrayList<>();
    private List<View> doubleView = new ArrayList<>();
    private List<View> scaleView = new ArrayList<>();
    private List<View> amplifyView = new ArrayList<>();

    private WindowManager windowManager;

    private WindowManager.LayoutParams layoutParams;

    private NumberPicker modify_dialog_double_click_number_picker;

    private Button modify_dialog_double_click_up;
    private Button modify_dialog_double_click_down;
//    private TextView modify_dialog_double_click_count;

    private TextView curCount;

    private Rect refBounds;
    private Rect targetBounds;
    private String targetPackage;

    public void setWindowContext(@Nullable Rect refBounds, @Nullable Rect targetBounds, @Nullable String targetPackage) {
        this.refBounds = refBounds != null ? new Rect(refBounds) : null;
        this.targetBounds = targetBounds != null ? new Rect(targetBounds) : null;
        this.targetPackage = (targetPackage != null && !targetPackage.isEmpty()) ? targetPackage : null;
    }

    @Nullable
    public String getTargetPackage() {
        return targetPackage;
    }

    public Boolean getScale() {
        return scale;
    }

    public void setScale(Boolean scale) {
        this.scale = scale;
    }

    public Boolean getCursorSwitch() {
        return cursorSwitch;
    }

    public void setCursorSwitch(Boolean cursorSwitch) {
        this.cursorSwitch = cursorSwitch;
    }

    public void setDialogSwitch(Boolean dialogSwitch){
        this.dialogSwitch = dialogSwitch;
    }

    public Boolean getDialogSwitch(){
        return dialogSwitch;
    }

    public void setEventType(Integer eventType) {
        this.eventType = eventType;
    }

    public ModifyDialog(@NonNull Context context,String planName) {
        super(context);
        this.planName = planName;
    }

    @Override
    protected int getLayoutId() {
        return R.layout.dialog_modify;
    }

    @Override
    protected int getWidth() {
        return WindowManager.LayoutParams.MATCH_PARENT;
    }

    @Override
    protected int getHeight() {
        return WindowManager.LayoutParams.MATCH_PARENT;
    }

    @Override
    protected void onInited() {
        windowManager = createWindow();
        layoutParams = createLayoutParams();
    }
    
    @SuppressLint({"MissingInflatedId", "ClickableViewAccessibility","ResourceType"})
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            if(eventType == Constant.TAP_CLICK_EVENT){
                createTapClick(event);
            }else if(eventType == Constant.DIRECTION_KEY){
                createDirectClick(event);
            }else if(eventType == Constant.DOUBLE_CLICK_EVENT){
                createDoubleClick(event);
            }else if(eventType == Constant.SCALE){
                createScale(event);
            } else if (eventType == Constant.AMPLIFY) {
                createAmplify(event);
            }

        }
        return super.onTouchEvent(event);
    }


    public void createTapClick(MotionEvent event){
        // 点击事件
        View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_tap_click,null,false);
//                curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
//                curHintText = view.findViewById(R.id.modify_dialog_tap_click_hint);
        int itemSize = DensityUtil.dip2px(getContext(), 70);
        layoutParams.width = itemSize;
        layoutParams.height = itemSize;
        layoutParams.x = (int)event.getRawX() - layoutParams.width/2;
        layoutParams.y = (int)event.getRawY() - layoutParams.height/2;
        windowManager.addView(view,layoutParams);
        if(curText != null){
            curText.setTextColor(Color.WHITE);
        }
        curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
        curText.setTextColor(Color.RED);
        curView = view;
        tapView.add(view);
        allView.add(view);
        dragView(view,"");
    }

    public void createAmplify(MotionEvent event){
        // 点击事件
        View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_amplify,null,false);
//                curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
//                curHintText = view.findViewById(R.id.modify_dialog_tap_click_hint);
        int itemSize = DensityUtil.dip2px(getContext(), 70);
        layoutParams.width = itemSize;
        layoutParams.height = itemSize;
        layoutParams.x = (int)event.getRawX() - layoutParams.width/2;
        layoutParams.y = (int)event.getRawY() - layoutParams.height/2;
        windowManager.addView(view,layoutParams);
        if(curText != null){
            curText.setTextColor(Color.WHITE);
        }
        curText = view.findViewById(R.id.modify_dialog_scale_edit);
        curText.setTextColor(Color.RED);
        curView = view;
        amplifyView.add(view);
        allView.add(view);
        dragView(view,"");
    }

    public void createScale(MotionEvent event){
        // 点击事件
        View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_scale,null,false);
//                curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
//                curHintText = view.findViewById(R.id.modify_dialog_tap_click_hint);
        int itemSize = DensityUtil.dip2px(getContext(), 70);
        layoutParams.width = itemSize;
        layoutParams.height = itemSize;
        layoutParams.x = (int)event.getRawX() - layoutParams.width/2;
        layoutParams.y = (int)event.getRawY() - layoutParams.height/2;
        windowManager.addView(view,layoutParams);
        if(curText != null){
            curText.setTextColor(Color.WHITE);
        }
        curText = view.findViewById(R.id.modify_dialog_scale_edit);
        curText.setTextColor(Color.RED);
        curView = view;
        scaleView.add(view);
        allView.add(view);
        dragView(view,"");
    }


    @SuppressLint("MissingInflatedId")
    public void createDoubleClick(MotionEvent event){
        // 点击事件
        View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_double_click,null,false);
//                curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
//                curHintText = view.findViewById(R.id.modify_dialog_tap_click_hint);
        layoutParams.width = DensityUtil.dip2px(getContext(), 80);
        layoutParams.height = DensityUtil.dip2px(getContext(), 70);
        layoutParams.x = (int)event.getRawX() - layoutParams.width/2;
        layoutParams.y = (int)event.getRawY() - layoutParams.height/2;
        windowManager.addView(view,layoutParams);

        if(curText != null){
            curText.setTextColor(Color.WHITE);
        }
        curText = view.findViewById(R.id.modify_dialog_double_click_edit);
        curText.setTextColor(Color.RED);
        curView = view;
        doubleView.add(view);
        allView.add(view);
        dragView(view,"");
    }

    public void createDirectClick(MotionEvent event){
        // 方向键
        View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_direct_click,null,false);
        int directSize = DensityUtil.dip2px(getContext(), 96);
        layoutParams.width = directSize;
        layoutParams.height = directSize;
        layoutParams.x = (int)event.getRawX() - layoutParams.width/2;
        layoutParams.y = (int)event.getRawY() - layoutParams.height/2;
        windowManager.addView(view,layoutParams);
        if(curText != null){
            curText.setTextColor(Color.WHITE);
        }
        curText = view.findViewById(R.id.modify_dialog_direct_click_up);
        curText.setTextColor(Color.RED);
        curView = view;
        directView.add(view);
        allView.add(view);
        dragView(view,"");
    }


    @SuppressLint("SetTextI18n")
    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent event) {
        int metaState = event.getMetaState();
        boolean ctrlPressed = (metaState & KeyEvent.META_CTRL_ON) != 0;
        boolean altPressed = (metaState & KeyEvent.META_ALT_ON) != 0;
//        curText = curView.findViewById(R.id.modify_dialog_tap_click_edit);
        if(curText != null){
            if(event.getDisplayLabel() != 0 && ctrlPressed){
                curText.setText("CTRL+" + event.getDisplayLabel() );
                curText.setTextSize(8);
            }
            else if(event.getDisplayLabel() != 0 && altPressed){
                curText.setText("ALT+"+event.getDisplayLabel());
                curText.setTextSize(10);
            }
            else if(event.getDisplayLabel() != 0){
                curText.setText(String.valueOf(event.getDisplayLabel()));
            }
        }
        if(eventType == Constant.TAP_CLICK_EVENT){
            if(curText !=null &&!curText.getText().toString().equals("")){
                if(curView != null){
                    TextView curHintText = curView.findViewById(R.id.modify_dialog_tap_click_hint);
                    curHintText.setVisibility(View.GONE);
                }

            }

        }


        return super.onKeyUp(keyCode, event);
    }


    public int[] getCenterPostion(View view){
        // 获取TextView的左上角坐标
        int[] location = new int[2];
        view.getLocationOnScreen(location); // 或者使用getLocationInWindow(location)
        int width = view.getWidth();
        int height = view.getHeight();
        int centerX = location[0] + width / 2;
        int centerY = location[1] + height / 2;
        return new int[]{centerX,centerY};
    }


    // 创建窗口参数
    public WindowManager.LayoutParams createLayoutParams(){
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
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
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.gravity = Gravity.TOP | Gravity.START;
        params.width = 70;
        params.height = 70;
        return params;
    }

    // 创建窗口
    public WindowManager createWindow(){
        WindowManager windowManager = (WindowManager) getContext().getSystemService(WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getMetrics(displayMetrics);
        return windowManager;
    }


    @SuppressLint("ClickableViewAccessibility")
    public void dragView(View view,String methodName){
            createTextListener(view,eventType);

        // 单击事件

        view.setClickable(true);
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
                            layoutParams.x =x + moveX - layoutParams.width/2;
                            layoutParams.y =y + moveY - layoutParams.height/2;
                            //更新View的位置
                            windowManager.updateViewLayout(view, layoutParams);
                            x = nowX;
                            y = nowY;
                            return true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!isMoving) {
//                            curText = view.findViewById(R.id.modify_dialog_tap_click_edit);
//                            curHintText = view.findViewById(R.id.modify_dialog_tap_click_hint);
                            curView = view;

                            return true;
                        }
                        break;
                }
                return false;
            }
        });


    }



    @Override
    public void onClick(View view) {

    }

    // 保存时统一解析当前方案的 planId，不存在则创建，避免每个按键都查一次数据库
    private Integer getOrCreatePlanId() {
        List<Plan> plans = LitePal.where("planName = ?", planName).find(Plan.class);
        if (plans != null && plans.size() >= 1) {
            return plans.get(0).getId();
        }
        Plan plan = new Plan();
        plan.setPlanName(planName);
        plan.save();
        return plan.getId();
    }

    // 保存
    public void save(){
        save(targetBounds, targetPackage);
    }

    public void save(@Nullable Rect latestTargetBounds, @Nullable String latestTargetPackage){
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            LitePal.deleteAll(KeyMappingEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(DirectMappingEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(DoubleClickMappingEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(ScaleMappingEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(CursorEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(DialogEntity.class, "planId = ?" , plans.get(0).getId().toString());
            LitePal.deleteAll(AmplifyMappingEntity.class, "planId = ?" , plans.get(0).getId().toString());
        }
        // 更新方案记录的基准窗口与目标包名，后续窗口移动/缩放时以此自动换算
        Integer planId = getOrCreatePlanId();
        Rect saveRect = WindowCoordinateMapper.isValidRect(latestTargetBounds) ? latestTargetBounds : targetBounds;
        String savePkg = (latestTargetPackage != null && !latestTargetPackage.isEmpty()) ? latestTargetPackage : targetPackage;
        Plan plan = LitePal.find(Plan.class, planId);
        if (plan != null) {
            if (WindowCoordinateMapper.isValidRect(saveRect)) {
                plan.setRefBounds(saveRect);
            }
            if (savePkg != null && !savePkg.isEmpty()) {
                plan.setTargetPackage(savePkg);
            }
            plan.save();
        }
        // 保存单个按键
        saveTapEvent();
        // 保存方向键
        saveDirectEvent();
        // 保存连击键
        saveDoubleClickEvent();
        // 保存缩放键
        saveScaleEvent();
        // 保存鼠标状态
        saveCursor();

        saveDialog();

        saveAmplifyEvent();


        if(allView != null && !allView.isEmpty()){
            for (View view : allView){
                if (view.isAttachedToWindow()) {
                    try {
                        windowManager.removeView(view);
                    } catch (IllegalArgumentException e) {
                        e.printStackTrace();
                    }
                }
            }
        }
        assert allView != null;
        allView.clear();
        tapView.clear();
        directView.clear();
        doubleView.clear();
        scaleView.clear();
        amplifyView.clear();
        dismiss();
    }

    public void saveCursor(){
        CursorEntity cursorEntity = new CursorEntity();
        cursorEntity.setCursorSwitch(cursorSwitch);
        cursorEntity.setPlanId(getOrCreatePlanId());
        cursorEntity.save();
    }

    public void saveDialog(){
        DialogEntity dialogEntity = new DialogEntity();
        dialogEntity.setDialogSwitch(dialogSwitch);
        dialogEntity.setPlanId(getOrCreatePlanId());
        dialogEntity.save();
    }

    public void saveTapEvent(){
        if (tapView.isEmpty()) {
            return;
        }
        Integer planId = getOrCreatePlanId();
        // 单机事件view
        for (View view : tapView){
            // 清空已有的保存
            // 保存KeyMappingEntity
            KeyMappingEntity keyMapping = new KeyMappingEntity();
            int[] centerPostion = getCenterPostion(view);
            keyMapping.setX(centerPostion[0]);
            keyMapping.setY(centerPostion[1]);
            TextView textView = view.findViewById(R.id.modify_dialog_tap_click_edit);
            if(textView.getText().toString().isEmpty()){
                continue;
            }
            String keyValue = textView.getText().toString();
            keyMapping.setKeyValue(keyValue);
            keyMapping.setEventType(Constant.TAP_CLICK_EVENT);
            keyMapping.setPlanId(planId);

            // 单个按键
            if(keyValue.length() == 1){
                int keycode = KeyEvent.keyCodeFromString(keyValue);
                keyMapping.setKeycode(keycode);
                keyMapping.setCombination(false);
                keyMapping.setCombinationKeyCode(0);
            }
            keyMapping.save();
        }
    }

    // 保存缩放事件
    public void saveScaleEvent(){
        if (scaleView.isEmpty()) {
            return;
        }
        Integer planId = getOrCreatePlanId();
        // 单机事件view
        for (View view : scaleView){
            // 清空已有的保存
            // 保存KeyMappingEntity
            ScaleMappingEntity keyMapping = new ScaleMappingEntity();
            int[] centerPostion = getCenterPostion(view);
            keyMapping.setX(centerPostion[0]);
            keyMapping.setY(centerPostion[1]);
            TextView textView = view.findViewById(R.id.modify_dialog_scale_edit);
            if(textView.getText().toString().isEmpty()){
                continue;
            }
            String keyValue = textView.getText().toString();
            keyMapping.setKeyValue(keyValue);
            keyMapping.setEventType(Constant.SCALE);
            keyMapping.setPlanId(planId);

            // 单个按键
            if(keyValue.length() == 1){
                int keycode = KeyEvent.keyCodeFromString(keyValue);
                keyMapping.setKeycode(keycode);
                keyMapping.setCombination(false);
                keyMapping.setCombinationKeyCode(0);
            }
            keyMapping.save();
        }
    }

    public void saveAmplifyEvent(){
        if(amplifyView == null || amplifyView.isEmpty()){
            return;
        }
        Integer planId = getOrCreatePlanId();
        // 单机事件view
        for (View view : amplifyView){
            // 清空已有的保存
            // 保存KeyMappingEntity
            AmplifyMappingEntity keyMapping = new AmplifyMappingEntity();
            int[] centerPostion = getCenterPostion(view);
            keyMapping.setX(centerPostion[0]);
            keyMapping.setY(centerPostion[1]);
            TextView textView = view.findViewById(R.id.modify_dialog_scale_edit);
            if(textView.getText().toString().isEmpty()){
                continue;
            }
            String keyValue = textView.getText().toString();
            keyMapping.setKeyValue(keyValue);
            keyMapping.setEventType(Constant.AMPLIFY);
            keyMapping.setPlanId(planId);

            // 单个按键
            if(keyValue.length() == 1){
                int keycode = KeyEvent.keyCodeFromString(keyValue);
                keyMapping.setKeycode(keycode);
                keyMapping.setCombination(false);
                keyMapping.setCombinationKeyCode(0);
            }
            keyMapping.save();
        }
    }

    // 保存方向键
    public void saveDirectEvent(){
         if (directView.isEmpty()) {
             return;
         }
         Integer planId = getOrCreatePlanId();
         for(View view : directView){
             DirectMappingEntity directMappingEntity = new DirectMappingEntity();
             int[] centerPostion = getCenterPostion(view);
             directMappingEntity.setX(centerPostion[0]);
             directMappingEntity.setY(centerPostion[1]);
             // 上键
             TextView up = view.findViewById(R.id.modify_dialog_direct_click_up);
             String upKeyValue = up.getText().toString();
             directMappingEntity.setUpKeyValue(upKeyValue);
             if(upKeyValue.length() == 1){
                 int keycode = KeyEvent.keyCodeFromString(upKeyValue);
                 directMappingEntity.setUpKeycode(keycode);
                 directMappingEntity.setUpCombination(false);
                 directMappingEntity.setUpCombinationKeyCode(0);
             }
             // 下键
             TextView down = view.findViewById(R.id.modify_dialog_direct_click_down);
             String downKeyValue = down.getText().toString();
             directMappingEntity.setDownKeyValue(downKeyValue);
             if(downKeyValue.length() == 1){
                 int keycode = KeyEvent.keyCodeFromString(downKeyValue);
                 directMappingEntity.setDownKeycode(keycode);
                 directMappingEntity.setDownCombination(false);
                 directMappingEntity.setDownCombinationKeyCode(0);
             }
             // 左键
             TextView left = view.findViewById(R.id.modify_dialog_direct_click_left);
             String leftKeyValue = left.getText().toString();
             directMappingEntity.setLeftKeyValue(leftKeyValue);
             if(leftKeyValue.length() == 1){
                 int keycode = KeyEvent.keyCodeFromString(leftKeyValue);
                 directMappingEntity.setLeftKeycode(keycode);
                 directMappingEntity.setLeftCombination(false);
                 directMappingEntity.setLeftCombinationKeyCode(0);
             }
             // 右键
             TextView right = view.findViewById(R.id.modify_dialog_direct_click_right);
             String rightKeyValue = right.getText().toString();
             directMappingEntity.setRightKeyValue(rightKeyValue);
             if(rightKeyValue.length() == 1){
                 int keycode = KeyEvent.keyCodeFromString(rightKeyValue);
                 directMappingEntity.setRightKeycode(keycode);
                 directMappingEntity.setRightCombination(false);
                 directMappingEntity.setRightCombinationKeyCode(0);
             }

             directMappingEntity.setEventType(Constant.DIRECTION_KEY);
             directMappingEntity.setPlanId(planId);

             directMappingEntity.save();
         }
    }
    // 保存连击事件
    public void saveDoubleClickEvent(){
        if (doubleView.isEmpty()) {
            return;
        }
        Integer planId = getOrCreatePlanId();
        // 清空已有的保存
        // 保存KeyMappingEntity
        for(View view : doubleView){
            DoubleClickMappingEntity keyMapping = new DoubleClickMappingEntity();
            int[] centerPostion = getCenterPostion(view);
            keyMapping.setX(centerPostion[0]);
            keyMapping.setY(centerPostion[1]);
            TextView textView = view.findViewById(R.id.modify_dialog_double_click_edit);
            if(textView.getText().toString().isEmpty()){
                continue;
            }
            String keyValue = textView.getText().toString();
            keyMapping.setKeyValue(keyValue);
            keyMapping.setEventType(Constant.DOUBLE_CLICK_EVENT);
            TextView countText = view.findViewById(R.id.modify_dialog_double_click_count);
            String count = countText.getText().toString();
            keyMapping.setCount(Integer.valueOf(count));
            keyMapping.setPlanId(planId);

            // 单个按键
            if(keyValue.length() == 1){
                int keycode = KeyEvent.keyCodeFromString(keyValue);
                keyMapping.setKeycode(keycode);
                keyMapping.setCombination(false);
                keyMapping.setCombinationKeyCode(0);
            }
            keyMapping.save();
        }
    }




    public void showTapEvent(){
        List<KeyMappingEntity> curKeyMappingEntity = new ArrayList<>();
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(KeyMappingEntity.class);
        }
        for (KeyMappingEntity entity : curKeyMappingEntity){
            View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_tap_click, null, false);
            TextView modify_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_tap_click_edit);
            modify_dialog_tap_click_edit.setText(entity.getKeyValue());
            tapView.add(view);
            allView.add(view);
            eventType = entity.getEventType();
            dragView(view,"");
            int itemSize = DensityUtil.dip2px(getContext(), 70);
            layoutParams.width = itemSize;
            layoutParams.height = itemSize;
            int[] pos = WindowCoordinateMapper.mapPoint(entity.getX(), entity.getY(), refBounds, targetBounds);
            layoutParams.x = pos[0] - layoutParams.width/2;
            layoutParams.y = pos[1] - layoutParams.height/2;
            windowManager.addView(view,layoutParams);
            createTextListener(view,entity.getEventType());
        }

    }

    public void showAmplifyEvent(){

        List<AmplifyMappingEntity> curKeyMappingEntity = new ArrayList<>();
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(AmplifyMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(getContext(), 70);
        for (AmplifyMappingEntity entity : curKeyMappingEntity){
            View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_amplify, null, false);
            TextView modify_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_scale_edit);
            modify_dialog_tap_click_edit.setText(entity.getKeyValue());
            // 必须放入 amplifyView，之前误放入 scaleView，导致保存时放大被当成缩小写入
            amplifyView.add(view);
            allView.add(view);
            eventType = entity.getEventType();
            dragView(view,"");
            layoutParams.width = itemSize;
            layoutParams.height = itemSize;
            int[] pos = WindowCoordinateMapper.mapPoint(entity.getX(), entity.getY(), refBounds, targetBounds);
            layoutParams.x = pos[0] - layoutParams.width/2;
            layoutParams.y = pos[1] - layoutParams.height/2;
            windowManager.addView(view,layoutParams);
            createTextListener(view,entity.getEventType());
        }

    }

    public void showScaleEvent(){

        List<ScaleMappingEntity> curKeyMappingEntity = new ArrayList<>();
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(ScaleMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(getContext(), 70);
        for (ScaleMappingEntity entity : curKeyMappingEntity){
            View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_scale, null, false);
            TextView modify_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_scale_edit);
            modify_dialog_tap_click_edit.setText(entity.getKeyValue());
            scaleView.add(view);
            allView.add(view);
            eventType = entity.getEventType();
            dragView(view,"");
            layoutParams.width = itemSize;
            layoutParams.height = itemSize;
            int[] pos = WindowCoordinateMapper.mapPoint(entity.getX(), entity.getY(), refBounds, targetBounds);
            layoutParams.x = pos[0] - layoutParams.width/2;
            layoutParams.y = pos[1] - layoutParams.height/2;
            windowManager.addView(view,layoutParams);
            createTextListener(view,entity.getEventType());
        }

    }

    public void showDirectEvent(){
        int directSize = DensityUtil.dip2px(getContext(), 96);
        layoutParams.width = directSize;
        layoutParams.height = directSize;

        List<DirectMappingEntity> directMappingEntities = new ArrayList<>();
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            directMappingEntities = LitePal.where("planId = ?", plan.getId().toString()).find(DirectMappingEntity.class);
        }
        for (DirectMappingEntity entity : directMappingEntities){
            View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_direct_click, null, false);
            TextView up = view.findViewById(R.id.modify_dialog_direct_click_up);
            up.setText(entity.getUpKeyValue());
            TextView down = view.findViewById(R.id.modify_dialog_direct_click_down);
            down.setText(entity.getDownKeyValue());
            TextView left = view.findViewById(R.id.modify_dialog_direct_click_left);
            left.setText(entity.getLeftKeyValue());
            TextView right = view.findViewById(R.id.modify_dialog_direct_click_right);
            right.setText(entity.getRightKeyValue());
            directView.add(view);
            allView.add(view);
            eventType = entity.getEventType();
            dragView(view,"");
            int[] pos = WindowCoordinateMapper.mapPoint(entity.getX(), entity.getY(), refBounds, targetBounds);
            layoutParams.x = pos[0] - layoutParams.width/2;
            layoutParams.y = pos[1] - layoutParams.height/2;
            windowManager.addView(view,layoutParams);
            createTextListener(view,entity.getEventType());
        }

    }

    @SuppressLint("SetTextI18n")
    public void showDoubleClickEvent(){
        List<DoubleClickMappingEntity> curKeyMappingEntity = new ArrayList<>();
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(DoubleClickMappingEntity.class);
        }
        int itemW = DensityUtil.dip2px(getContext(), 80);
        int itemH = DensityUtil.dip2px(getContext(), 70);
        for (DoubleClickMappingEntity entity : curKeyMappingEntity){
            View view = LayoutInflater.from(getContext()).inflate(R.layout.modify_dialog_double_click, null, false);
            TextView modify_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_double_click_edit);
            modify_dialog_tap_click_edit.setText(entity.getKeyValue());
            TextView count = view.findViewById(R.id.modify_dialog_double_click_count);
            count.setText(entity.getCount().toString());
            doubleView.add(view);
            allView.add(view);
            eventType = entity.getEventType();
            dragView(view,"");
            layoutParams.width = itemW;
            layoutParams.height = itemH;
            int[] pos = WindowCoordinateMapper.mapPoint(entity.getX(), entity.getY(), refBounds, targetBounds);
            layoutParams.x = pos[0] - layoutParams.width/2;
            layoutParams.y = pos[1] - layoutParams.height/2;
            windowManager.addView(view,layoutParams);
            createTextListener(view,entity.getEventType());
        }
    }

    public void showCursor(){
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        List<CursorEntity> cursorEntity = new ArrayList<>();
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            cursorEntity = LitePal.where("planId = ?", plan.getId().toString()).find(CursorEntity.class);
        }
        if(cursorEntity!= null && !cursorEntity.isEmpty()){
            CursorEntity cursor = cursorEntity.get(0);
            if (cursor.getCursorSwitch() != null) {
                cursorSwitch = cursor.getCursorSwitch();
            }
        }
    }

    public void showDialog(){
        // 取出planId
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        List<DialogEntity> dialogEntities = new ArrayList<>();
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            dialogEntities = LitePal.where("planId = ?", plan.getId().toString()).find(DialogEntity.class);
        }
        if(dialogEntities!= null && !dialogEntities.isEmpty()){
            DialogEntity dialog = dialogEntities.get(0);
            dialogSwitch = dialog.getDialogSwitch();
        }
    }

    // 从数据库取出所有事件
    public void showView(){
        showTapEvent();
        showDirectEvent();
        showDoubleClickEvent();
        showScaleEvent();
        showCursor();
        showDialog();
        showAmplifyEvent();
    }





    public void cancel(){
        if(windowManager !=null && allView != null && !allView.isEmpty()){
            for(View view: allView){
                if (view.isAttachedToWindow()) {
                    try {
                        windowManager.removeView(view);
                    } catch (IllegalArgumentException e) {
                        e.printStackTrace();
                    }
                }
            }
            allView.clear();
            tapView.clear();
            directView.clear();
            doubleView.clear();
            scaleView.clear();
            amplifyView.clear();
        }
        dismiss();

    }



    @SuppressLint({"ClickableViewAccessibility","SetTextI18n"})
    public void createTextListener(View view,Integer evn){
        if(view == null) return;
        if(evn == Constant.TAP_CLICK_EVENT){
                TextView textView = view.findViewById(R.id.modify_dialog_tap_click_edit);
                if(textView != null){
                    textView.setOnTouchListener(new View.OnTouchListener() {
                        @Override
                        public boolean onTouch(View view, MotionEvent motionEvent) {
                            if(curText != null)
                                curText.setTextColor(Color.WHITE);
                            curText = textView;
                            curText.setTextColor(Color.RED);
                            eventType = evn;
                            return false;
                        }
                    });
                }
            ImageView imageView = view.findViewById(R.id.modify_dialog_tap_click_delete);
            imageView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    windowManager.removeView(view);
                    tapView.remove(view);
                    allView.remove(view);
                }
            });


        }

        if(evn == Constant.DOUBLE_CLICK_EVENT){
            TextView textView = view.findViewById(R.id.modify_dialog_double_click_edit);
            modify_dialog_double_click_up = view.findViewById(R.id.modify_dialog_double_click_up);
            modify_dialog_double_click_down = view.findViewById(R.id.modify_dialog_double_click_down);
            TextView modify_dialog_double_click_count = view.findViewById(R.id.modify_dialog_double_click_count);
            curCount = modify_dialog_double_click_count;
            if(textView != null){
                textView.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = textView;
                        curText.setTextColor(Color.RED);
                        curCount = modify_dialog_double_click_count;
                        eventType = evn;
                        return false;
                    }
                });
            }
            ImageView imageView = view.findViewById(R.id.modify_dialog_double_click_delete);
            imageView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    windowManager.removeView(view);
                    doubleView.remove(view);
                    allView.remove(view);
                }
            });
            modify_dialog_double_click_up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    curCount = modify_dialog_double_click_count;
                    Integer count = Integer.valueOf(curCount.getText().toString());
                    count = count -1;
                    if(count <= 0){
                        count = 1;
                        curCount.setText(count.toString());
                    }
                    curCount.setText(count.toString());
                }
            });
            modify_dialog_double_click_down = view.findViewById(R.id.modify_dialog_double_click_down);
            modify_dialog_double_click_down.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    curCount = modify_dialog_double_click_count;
                    Integer count = Integer.valueOf(curCount.getText().toString());
                    count = count + 1;
                    if(count >=100){
                        count = 99;
                    }
                    curCount.setText(count.toString());
                }
            });

        }

        if(evn == Constant.DIRECTION_KEY){

            ImageView imageView = view.findViewById(R.id.modify_dialog_tap_click_delete);
            imageView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    windowManager.removeView(view);
                    directView.remove(view);
                    allView.remove(view);
                }
            });

            TextView up = view.findViewById(R.id.modify_dialog_direct_click_up);
            if(up != null){
                up.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = up;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }

            TextView down = view.findViewById(R.id.modify_dialog_direct_click_down);
            if(down != null){
                down.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = down;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }


            TextView left = view.findViewById(R.id.modify_dialog_direct_click_left);
            if(left != null){
                left.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = left;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }

            TextView right = view.findViewById(R.id.modify_dialog_direct_click_right);
            if(right != null){
                right.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = right;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }

        }

        if(evn == Constant.SCALE){
            TextView textView = view.findViewById(R.id.modify_dialog_scale_edit);
            if(textView != null){
                textView.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = textView;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }
            ImageView imageView = view.findViewById(R.id.modify_dialog_scale_delete);
            imageView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    windowManager.removeView(view);
                    allView.remove(view);
                    scaleView.remove(view);
                }
            });


        }

        if(evn == Constant.AMPLIFY){
            TextView textView = view.findViewById(R.id.modify_dialog_scale_edit);
            if(textView != null){
                textView.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View view, MotionEvent motionEvent) {
                        if(curText != null)
                            curText.setTextColor(Color.WHITE);
                        curText = textView;
                        curText.setTextColor(Color.RED);
                        eventType = evn;
                        return false;
                    }
                });
            }
            ImageView imageView = view.findViewById(R.id.modify_dialog_scale_delete);
            imageView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    windowManager.removeView(view);
                    amplifyView.remove(view);
                    allView.remove(view);
                }
            });


        }

    }




}
