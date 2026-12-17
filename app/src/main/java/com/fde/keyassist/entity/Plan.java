package com.fde.keyassist.entity;

import android.graphics.Rect;

import org.litepal.crud.LitePalSupport;

//project
public class Plan extends LitePalSupport {
    private Integer id;
    private String planName;
    // 保存按键时目标游戏窗口的基准区域，用于窗口移动/缩放时自动换算坐标
    private Integer refLeft;
    private Integer refTop;
    private Integer refRight;
    private Integer refBottom;
    private String targetPackage;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getPlanName() {
        return planName;
    }

    public void setPlanName(String planName) {
        this.planName = planName;
    }

    public Integer getRefLeft() {
        return refLeft;
    }

    public void setRefLeft(Integer refLeft) {
        this.refLeft = refLeft;
    }

    public Integer getRefTop() {
        return refTop;
    }

    public void setRefTop(Integer refTop) {
        this.refTop = refTop;
    }

    public Integer getRefRight() {
        return refRight;
    }

    public void setRefRight(Integer refRight) {
        this.refRight = refRight;
    }

    public Integer getRefBottom() {
        return refBottom;
    }

    public void setRefBottom(Integer refBottom) {
        this.refBottom = refBottom;
    }

    public String getTargetPackage() {
        return targetPackage;
    }

    public void setTargetPackage(String targetPackage) {
        this.targetPackage = targetPackage;
    }

    public boolean hasRefBounds() {
        return refLeft != null && refTop != null && refRight != null && refBottom != null
                && refRight > refLeft && refBottom > refTop;
    }

    public Rect getRefBounds() {
        if (!hasRefBounds()) {
            return null;
        }
        return new Rect(refLeft, refTop, refRight, refBottom);
    }

    public void setRefBounds(Rect rect) {
        if (rect != null && rect.width() > 0 && rect.height() > 0) {
            this.refLeft = rect.left;
            this.refTop = rect.top;
            this.refRight = rect.right;
            this.refBottom = rect.bottom;
        }
    }

    public Plan() {
    }

    public Plan(Integer id, String planName) {
        this.id = id;
        this.planName = planName;
    }
}
