package com.kodu16.vsie.content.controlseat.automatic;

import com.kodu16.vsie.registries.ModNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** One supported behavior with separate editable shield and IFF fields. */
public class AutomaticControlSeatScreen extends AbstractContainerScreen<AutomaticControlSeatMenu> {
    private EditBox ally,enemy,hits,recovery,strength;
    private boolean invalid;
    public AutomaticControlSeatScreen(AutomaticControlSeatMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title);imageWidth=276;imageHeight=260;
    }
    @Override protected void init() {
        super.init();
        ally=input(58,menu.settings.getString("ally"),64);
        enemy=input(86,menu.settings.getString("enemy"),64);
        hits=input(114,Integer.toString(menu.settings.getInt("ShieldCapacity")),6);
        recovery=input(142,Integer.toString(menu.settings.getInt("RecoveryTicks")/20),4);
        strength=input(170,Double.toString(menu.settings.getDouble("WeaponStrength")),12);
        addRenderableWidget(Button.builder(Component.literal("保存"),button -> save())
                .bounds(leftPos+44,topPos+228,80,20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"),button -> minecraft.player.closeContainer())
                .bounds(leftPos+152,topPos+228,80,20).build());
    }
    private EditBox input(int y,String value,int length) {
        var box=new EditBox(font,leftPos+126,topPos+y,136,20,Component.empty());
        box.setMaxLength(length);box.setValue(value);addRenderableWidget(box);return box;
    }
    private void save() {
        try {
            int count=Integer.parseInt(hits.getValue()),seconds=Integer.parseInt(recovery.getValue());
            double multiplier=Double.parseDouble(strength.getValue());
            if (count < 1 || count > 100000 || seconds < 1 || seconds > 3600
                    || !Double.isFinite(multiplier) || multiplier <= 0 || multiplier > 1000) {invalid=true;return;}
            ModNetworking.sendToServer(new AutomaticSeatSettingsPacket(menu.pos,enemy.getValue(),ally.getValue(),count,seconds,multiplier));
            minecraft.player.closeContainer();
        } catch (NumberFormatException exception) {invalid=true;}
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY) {
        g.fill(leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xff202832);
    }
    @Override protected void renderLabels(GuiGraphics g,int mouseX,int mouseY) {
        g.drawString(font,title,12,10,0xffffff,false);
        g.drawString(font,"行为：向前直行 10 格/秒",12,34,0xbcd4e5,false);
        String[] labels={"友方 IFF","敌方 IFF","护盾承受次数","恢复时间（秒）","武装强度（正数）"};
        for(int i=0;i<labels.length;i++) g.drawString(font,labels[i],12,64+i*28,0xffffff,false);
        g.drawString(font,invalid ? "强度必须为 0–1000 内的正数" : "护盾半径＝长方体体对角线 ÷ 1.75",12,208,
                invalid ? 0xff7777 : 0xbcd4e5,false);
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        renderBackground(g,x,y,partial);super.render(g,x,y,partial);renderTooltip(g,x,y);
    }
}

