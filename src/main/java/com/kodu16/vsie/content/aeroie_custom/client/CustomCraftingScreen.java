package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingMenu;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import java.util.*;

/** Survival browser combines the existing passive model renderer with real synchronized inventory slots. */
public final class CustomCraftingScreen extends AbstractContainerScreen<CustomCraftingMenu> {
    private static final String PREFIX="screen.vsie.custom_crafting.";
    private static final String[] TYPES={"turret","weapon","thruster","decoration"};
    private final Inventory inventory;
    private final boolean[] enabled={true,true,true,true};
    private final List<Integer> visible=new ArrayList<>();
    private int selected=-1,first,costFirst,knownSize=-1,drag=-1;
    private float yaw=CustomDeviceEditorCamera.INITIAL_YAW_DEGREES,pitch=25,zoom=24,panX,panY;
    public CustomCraftingScreen(CustomCraftingMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title);this.inventory=inventory;imageWidth=CustomCraftingMenu.WIDTH;imageHeight=CustomCraftingMenu.HEIGHT;
    }
    private static Component text(String key){return Component.translatable(PREFIX+key);}
    private CustomDeviceDefinition definition(){return selected<0 || selected>=menu.definitions().size()?null:menu.definitions().get(selected);}
    private void refresh() {
        visible.clear();
        for(int i=0;i<menu.definitions().size();i++) {
            int type=CustomDeviceDefinition.DEVICE_TYPES.indexOf(menu.definitions().get(i).deviceType);
            if(type>=0 && enabled[type])visible.add(i);
        }
        if(!visible.contains(selected)) {selected=visible.isEmpty()?-1:visible.getFirst();frame();}
        first=Math.clamp(first,0,Math.max(0,visible.size()-3));knownSize=menu.definitions().size();
    }
    /** Refit after the server library becomes available; native models use their actual bone hierarchy. */
    public void serverAssetsReady() { frame(); }
    private void frame() {
        var definition=definition();yaw=CustomDeviceEditorCamera.initialYaw(definition!=null && definition.isGeckoAsset());pitch=25;costFirst=0;
        var frame=CustomDevicePreviewFraming.fit(definition,192,62,yaw,pitch);
        zoom=frame.scale();panX=frame.panX();panY=frame.panY();
    }
    private List<Map.Entry<Item,Integer>> costs() {
        if(definition()==null)return List.of();
        try{return new ArrayList<>(CustomCraftingMenu.costs(definition()).entrySet());}
        catch(IllegalArgumentException e){return List.of();}
    }
    private boolean canCraft() {
        if(definition()==null || inventory.player.isSpectator())return false;
        var costs=costs();if(costs.isEmpty())return false;
        for(var row:costs)if(CustomCraftingMenu.available(inventory,row.getKey())<row.getValue())return false;
        return true;
    }
    @Override protected void renderBg(GuiGraphics g,float tick,int mx,int my) {
        if(knownSize!=menu.definitions().size())refresh();
        int x=leftPos,y=topPos;
        CustomEditorTheme.panel(g,x,y,imageWidth,imageHeight);
        CustomEditorTheme.strip(g,x+4,y+4,x+imageWidth-4,y+47);
        g.drawString(font,title,x+12,y+12,0xFF87CEFA,false);
        for(int i=0;i<4;i++) {
            CustomEditorTheme.buttonWithLabel(g,font,Component.translatable("screen.vsie.custom_turret_selector.filter."+TYPES[i]),
                    x+10+i*86,y+27,82,18,enabled[i]);
        }
        g.fill(x+10,y+52,x+134,y+128,0xFF3D4249);
        for(int row=0;row<3 && first+row<visible.size();row++) {
            int index=visible.get(first+row),ry=y+53+row*24;var definition=menu.definitions().get(index);
            if(index==selected)g.fill(x+11,ry,x+133,ry+23,0xFF626B75);
            CustomDeviceIcons.draw(g,definition,x+15,ry+3,16);
            g.drawString(font,font.plainSubstrByWidth(definition.name,92),x+36,ry+7,0xFFE4FAF7,false);
        }
        if(visible.isEmpty())g.drawWordWrap(font,text("empty"),x+16,y+61,112,0xFFAAC3C1);
        preview(g);
        g.drawString(font,Component.translatable("container.inventory"),x+12,y+136,0xFFAAC3C1,false);
        g.drawString(font,text("materials"),x+188,y+136,0xFFAAC3C1,false);
        // Slot backgrounds match the actual server menu positions exactly.
        for(var slot:menu.slots) {
            g.fill(x+slot.x-1,y+slot.y-1,x+slot.x+17,y+slot.y+17,0xFF1E242C);
            g.renderOutline(x+slot.x-1,y+slot.y-1,18,18,0xFF718091);
        }
        var costs=costs();costFirst=Math.clamp(costFirst,0,Math.max(0,costs.size()-3));
        for(int row=0;row<3 && costFirst+row<costs.size();row++) {
            var cost=costs.get(costFirst+row);int ry=y+149+row*19;
            g.renderItem(new ItemStack(cost.getKey()),x+188,ry);
            int have=CustomCraftingMenu.available(inventory,cost.getKey());
            g.drawString(font,font.plainSubstrByWidth(cost.getKey().getDescription().getString(),68),x+209,ry+4,0xFFE4FAF7,false);
            String amount=have+"/"+cost.getValue();
            g.drawString(font,amount,x+348-font.width(amount),ry+4,have>=cost.getValue()?0xFF9CD7C6:0xFFFF9696,false);
        }
        g.drawString(font,font.plainSubstrByWidth(text("consume_hint").getString(),242),x+12,y+229,0xFFAAC3C1,false);
        CustomEditorTheme.enabledButton(g,font,text("craft"),x+268,y+213,80,20,canCraft());
    }
    private void preview(GuiGraphics g) {
        int x=leftPos+144,y=topPos+52,w=204,h=76;
        g.fill(x,y,x+w,y+h,0xFF272A2F);var definition=definition();if(definition==null)return;
        g.enableScissor(x,y,x+w,y+h);g.flush();RenderSystem.depthMask(true);
        RenderSystem.clear(256,Minecraft.ON_OSX);RenderSystem.enableDepthTest();var pose=g.pose();pose.pushPose();
        try {
            pose.translate(x+w/2F+panX,y+h/2F+panY,200);pose.scale(zoom,-zoom,zoom);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));pose.mulPose(Axis.YP.rotationDegrees(yaw));
            if(definition.isGeckoAsset())CustomGeckoPreview.render(definition,pose,g.bufferSource(),LightTexture.FULL_BRIGHT);
            else CustomDeviceMeshRenderer.render(definition,pose,g.bufferSource(),LightTexture.FULL_BRIGHT);
            g.flush();
        } finally {pose.popPose();RenderSystem.clear(256,Minecraft.ON_OSX);RenderSystem.disableDepthTest();g.disableScissor();}
        g.drawString(font,font.plainSubstrByWidth(definition.name,w-12),x+6,y+6,0xFFE4FAF7,false);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){ }
    @Override public void render(GuiGraphics g,int mx,int my,float tick) {
        super.render(g,mx,my,tick);renderTooltip(g,mx,my);
        if(inside(mx,my,10,52,124,76)) {
            int row=(my-topPos-53)/24,index=first+row;
            if(row>=0 && index>=0 && index<visible.size())g.renderTooltip(font,Component.literal(menu.definitions().get(visible.get(index)).name),mx,my);
        }
        if(inside(mx,my,188,149,160,57)) {
            int index=costFirst+(my-topPos-149)/19;var costs=costs();
            if(index>=0 && index<costs.size())g.renderTooltip(font,new ItemStack(costs.get(index).getKey()),mx,my);
        }
    }
    private boolean inside(double x,double y,int bx,int by,int w,int h){return x>=leftPos+bx && x<leftPos+bx+w && y>=topPos+by && y<topPos+by+h;}
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0) {
            for(int i=0;i<4;i++)if(inside(x,y,10+i*86,27,82,18)){enabled[i]=!enabled[i];first=0;refresh();return true;}
            if(inside(x,y,10,52,124,76)) {
                int index=first+(int)(y-topPos-53)/24;
                if(index>=0 && index<visible.size()){selected=visible.get(index);frame();}return true;
            }
            if(inside(x,y,268,213,80,20)) {
                if(canCraft() && minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,selected);
                return true;
            }
        }
        if(inside(x,y,144,52,204,76) && button>=0 && button<=2){drag=button;return true;}
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(drag==button) {
            if(button==0){yaw+=(float)dx*.6F;pitch=Math.clamp(pitch+(float)dy*.6F,-89,89);}
            else{panX+=(float)dx;panY+=(float)dy;}return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(drag==button){drag=-1;return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy) {
        if(inside(x,y,144,52,204,76)){zoom=(float)Math.clamp(zoom*Math.pow(1.15,sy),.00001,4096);return true;}
        if(inside(x,y,10,52,124,76)){first=Math.clamp(first+(sy<0?1:-1),0,Math.max(0,visible.size()-3));return true;}
        if(inside(x,y,188,149,160,57)){costFirst=Math.clamp(costFirst+(sy<0?1:-1),0,Math.max(0,costs().size()-3));return true;}
        return super.mouseScrolled(x,y,sx,sy);
    }
}
