package com.fde.keyassist.dialog;

import static android.content.Context.WINDOW_SERVICE;

import static org.litepal.LitePalApplication.getContext;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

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
import java.util.List;


public class ApplyDialog {

    private static final class OverlayItem {
        final View view;
        final WindowManager.LayoutParams params;
        final int rawX;
        final int rawY;

        OverlayItem(View view, WindowManager.LayoutParams params, int rawX, int rawY) {
            this.view = view;
            this.params = params;
            this.rawX = rawX;
            this.rawY = rawY;
        }
    }

    private String planName;
    private WindowManager windowManager;
    private android.view.WindowManager.LayoutParams params;
    private Context context;
    private List<View> allView = new ArrayList<>();
    private final List<OverlayItem> overlayItems = new ArrayList<>();
    private Rect refBounds;
    private Rect currentBounds;
    private boolean overlaysVisible = true;
    private final int[] mappedPosBuf = new int[2];

    public ApplyDialog(String planName,Context context){
        this.planName = planName;
        this.context = context;
        init();
    }

    public void init(){
        windowManager = createWindow();
        params = createLayoutParams();
    }

    // 创建窗口
    public android.view.WindowManager createWindow(){
        android.view.WindowManager windowManager = (android.view.WindowManager) context.getSystemService(WINDOW_SERVICE);
        DisplayMetrics displayMetrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getMetrics(displayMetrics);
        return windowManager;
    }

    // 创建窗口参数
    public WindowManager.LayoutParams createLayoutParams(){
        int size = DensityUtil.dip2px(context, 70);
        return createItemLayoutParams(size, size);
    }

    private WindowManager.LayoutParams createItemLayoutParams(int width, int height) {
        WindowManager.LayoutParams itemParams = new WindowManager.LayoutParams();
        itemParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (Build.VERSION.SDK_INT >= 26) {
            itemParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            itemParams.type = WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;
        }
        itemParams.format = PixelFormat.TRANSLUCENT;
        itemParams.gravity = Gravity.TOP | Gravity.START;
        itemParams.width = width;
        itemParams.height = height;
        return itemParams;
    }

    public void setWindowBounds(@Nullable Rect refBounds, @Nullable Rect currentBounds) {
        this.refBounds = refBounds != null ? new Rect(refBounds) : null;
        this.currentBounds = currentBounds != null ? new Rect(currentBounds) : null;
    }

    public void setOverlaysVisible(boolean visible) {
        this.overlaysVisible = visible;
        int vis = visible ? View.VISIBLE : View.INVISIBLE;
        for (OverlayItem item : overlayItems) {
            if (item.view.getVisibility() != vis) {
                item.view.setVisibility(vis);
            }
        }
    }

    /**
     * 目标游戏窗口移动、缩放或显隐变化时实时更新所有按键提示浮标的位置与可见状态。
     */
    public void updateTargetWindow(@Nullable Rect refBounds, @Nullable Rect currentBounds, boolean visible) {
        this.refBounds = refBounds != null ? new Rect(refBounds) : null;
        if (currentBounds != null) {
            this.currentBounds = new Rect(currentBounds);
        }
        this.overlaysVisible = visible;
        int vis = visible ? View.VISIBLE : View.INVISIBLE;
        for (OverlayItem item : overlayItems) {
            if (item.view.getVisibility() != vis) {
                item.view.setVisibility(vis);
            }
            if (!visible || !item.view.isAttachedToWindow()) {
                continue;
            }
            WindowCoordinateMapper.mapPoint(item.rawX, item.rawY, this.refBounds, this.currentBounds, mappedPosBuf);
            int nextX = mappedPosBuf[0] - item.params.width / 2;
            int nextY = mappedPosBuf[1] - item.params.height / 2;
            if (item.params.x != nextX || item.params.y != nextY) {
                item.params.x = nextX;
                item.params.y = nextY;
                try {
                    windowManager.updateViewLayout(item.view, item.params);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void addOverlayView(View view, int width, int height, int rawX, int rawY) {
        WindowManager.LayoutParams itemParams = createItemLayoutParams(width, height);
        WindowCoordinateMapper.mapPoint(rawX, rawY, refBounds, currentBounds, mappedPosBuf);
        itemParams.x = mappedPosBuf[0] - width / 2;
        itemParams.y = mappedPosBuf[1] - height / 2;
        view.setVisibility(overlaysVisible ? View.VISIBLE : View.INVISIBLE);
        windowManager.addView(view, itemParams);
        allView.add(view);
        overlayItems.add(new OverlayItem(view, itemParams, rawX, rawY));
    }

    @SuppressLint("MissingInflatedId")
    public List<DirectMappingEntity> applyDirect(){
        List<DirectMappingEntity> directMappingEntities = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            directMappingEntities = LitePal.where("planId = ?", plan.getId().toString()).find(DirectMappingEntity.class);
        }

        for (DirectMappingEntity entity : directMappingEntities){
            View view = LayoutInflater.from(context).inflate(R.layout.modify_dialog_direct_click, null, false);
            TextView up = view.findViewById(R.id.modify_dialog_direct_click_up);
            up.setText(entity.getUpKeyValue());
            TextView down = view.findViewById(R.id.modify_dialog_direct_click_down);
            down.setText(entity.getDownKeyValue());
            TextView left = view.findViewById(R.id.modify_dialog_direct_click_left);
            left.setText(entity.getLeftKeyValue());
            TextView right = view.findViewById(R.id.modify_dialog_direct_click_right);
            right.setText(entity.getRightKeyValue());
            ImageView delete = view.findViewById(R.id.modify_dialog_tap_click_delete);
            delete.setVisibility(View.GONE);
//            TextView hint = view.findViewById(R.id.modify_dialog_direct_click_hint);
//            hint.setVisibility(View.GONE);
            int directSize = DensityUtil.dip2px(context, 84);
            addOverlayView(view, directSize, directSize, entity.getX(), entity.getY());
        }
        return directMappingEntities;
    }


    public List<KeyMappingEntity> applyTapClick(){
        cancal();
        List<KeyMappingEntity> curKeyMappingEntity = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(KeyMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(context, 70);
        for (KeyMappingEntity entity : curKeyMappingEntity){
            if(entity.getEventType() == Constant.TAP_CLICK_EVENT) {
                View view = LayoutInflater.from(context).inflate(R.layout.apply_dialog_tap_click, null, false);
                if(entity.getKeyValue() != null && !entity.getKeyValue().isEmpty()){
                    TextView apply_dialog_tap_click_edit = view.findViewById(R.id.apply_dialog_tap_click_edit);
                    apply_dialog_tap_click_edit.setText(entity.getKeyValue());
                }
                addOverlayView(view, itemSize, itemSize, entity.getX(), entity.getY());
            }

        }
        return curKeyMappingEntity;
    }

//    @SuppressLint("MissingInflatedId")
//    public List<KeyMappingEntity> apply(){
//        applyTapClick();
//        applyDirect();
//    }

    @SuppressLint("MissingInflatedId")
    public List<ScaleMappingEntity> applyScaleClick(){
        List<ScaleMappingEntity> curKeyMappingEntity = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(ScaleMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(context, 70);
        for (ScaleMappingEntity entity : curKeyMappingEntity){
            if(entity.getEventType() == Constant.SCALE) {
                View view = LayoutInflater.from(context).inflate(R.layout.modify_dialog_scale, null, false);
                ImageView imageView = view.findViewById(R.id.modify_dialog_scale_delete);
                imageView.setVisibility(View.GONE);
                TextView textView = view.findViewById(R.id.modify_dialog_scale_hint);
                textView.setVisibility(View.GONE);

                if(entity.getKeyValue() != null && !entity.getKeyValue().isEmpty()){
                    TextView apply_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_scale_edit);
                    apply_dialog_tap_click_edit.setText(entity.getKeyValue());
                }
                addOverlayView(view, itemSize, itemSize, entity.getX(), entity.getY());
            }

        }
        return curKeyMappingEntity;
    }


    @SuppressLint("MissingInflatedId")
    public List<AmplifyMappingEntity> applyAmplifyClick(){
        List<AmplifyMappingEntity> curKeyMappingEntity = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(AmplifyMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(context, 70);
        for (AmplifyMappingEntity entity : curKeyMappingEntity){
            if(entity.getEventType() == Constant.AMPLIFY) {
                View view = LayoutInflater.from(context).inflate(R.layout.modify_dialog_amplify, null, false);
                ImageView imageView = view.findViewById(R.id.modify_dialog_scale_delete);
                imageView.setVisibility(View.GONE);
                TextView textView = view.findViewById(R.id.modify_dialog_scale_hint);
                textView.setVisibility(View.GONE);

                if(entity.getKeyValue() != null && !entity.getKeyValue().isEmpty()){
                    TextView apply_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_scale_edit);
                    apply_dialog_tap_click_edit.setText(entity.getKeyValue());
                }
                addOverlayView(view, itemSize, itemSize, entity.getX(), entity.getY());
            }

        }
        return curKeyMappingEntity;
    }

    public List<DoubleClickMappingEntity> applyDoubleClick(){
        List<DoubleClickMappingEntity> curKeyMappingEntity = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            curKeyMappingEntity = LitePal.where("planId = ?", plan.getId().toString()).find(DoubleClickMappingEntity.class);
        }
        int itemSize = DensityUtil.dip2px(context, 70);
        for (DoubleClickMappingEntity entity : curKeyMappingEntity){
            if(entity.getEventType() == Constant.DOUBLE_CLICK_EVENT) {
                View view = LayoutInflater.from(context).inflate(R.layout.modify_dialog_double_click, null, false);
                ImageView modify_dialog_double_click_delete = view.findViewById(R.id.modify_dialog_double_click_delete);
                modify_dialog_double_click_delete.setVisibility(View.GONE);
                TextView modify_dialog_double_click_count = view.findViewById(R.id.modify_dialog_double_click_count);
                modify_dialog_double_click_count.setVisibility(View.GONE);
                Button modify_dialog_double_click_up = view.findViewById(R.id.modify_dialog_double_click_up);
                modify_dialog_double_click_up.setVisibility(View.GONE);
                Button modify_dialog_double_click_down = view.findViewById(R.id.modify_dialog_double_click_down);
                modify_dialog_double_click_down.setVisibility(View.GONE);
                TextView modify_dialog_tap_click_hint = view.findViewById(R.id.modify_dialog_tap_click_hint);
                modify_dialog_tap_click_hint.setVisibility(View.GONE);
                if(entity.getKeyValue() != null && !entity.getKeyValue().isEmpty()){
                    TextView apply_dialog_tap_click_edit = view.findViewById(R.id.modify_dialog_double_click_edit);
                    apply_dialog_tap_click_edit.setText(entity.getKeyValue());
                }
                addOverlayView(view, itemSize, itemSize, entity.getX(), entity.getY());
            }

        }
        return curKeyMappingEntity;
    }

    public Boolean applyCursor(){
        List<CursorEntity> cursorEntities = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            cursorEntities = LitePal.where("planId = ?", plan.getId().toString()).find(CursorEntity.class);
        }
        if(cursorEntities != null && !cursorEntities.isEmpty()){
            Boolean cursorSwitch = cursorEntities.get(0).getCursorSwitch();
            return cursorSwitch != null ? cursorSwitch : true;
        }
        return true;
    }

    public Boolean applyDialog(){
        List<DialogEntity> dialogEntities = new ArrayList<>();
        List<Plan> plans = LitePal.where("planName = ?",planName).find(Plan.class);
        if(plans != null && plans.size() >=1){
            Plan plan = plans.get(0);
            dialogEntities = LitePal.where("planId = ?", plan.getId().toString()).find(DialogEntity.class);
        }
        if(dialogEntities != null && !dialogEntities.isEmpty()){
            return dialogEntities.get(0).getDialogSwitch();
        }
        return false;
    }


    public void cancal(){
        if(windowManager!=null && allView!=null && !allView.isEmpty()){
            for(View view: allView){
                // 已分离的 view 再 remove 会抛 IllegalArgumentException，做下保护
                if(view.isAttachedToWindow()){
                    try {
                        windowManager.removeView(view);
                    } catch (IllegalArgumentException e) {
                        e.printStackTrace();
                    }
                }
            }
            allView.clear();
        }
        overlayItems.clear();



    }

}
