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
    private static final int ROWS=CustomCraftingMenu.BROWSER_ROWS, ROW_HEIGHT=CustomCraftingMenu.BROWSER_ROW_HEIGHT;
    private static final int CONTENT_HEIGHT=CustomCraftingMenu.BROWSER_HEIGHT, INV_Y=CustomCraftingMenu.INV_Y;
    private static final int CRAFT_Y=CustomCraftingMenu.HOTBAR_Y+6;
    private static final int PREVIEW_HEIGHT=76;
    // Description is passive wrapped text; only the component editor authors its value.
    private int descriptionFirst;
    private final Inventory inventory;
    // Category tabs are mutually exclusive and always keep one selected type.
    private int selectedType;
    private final List<Integer> visible=new ArrayList<>();
    private int selected=-1,first,costFirst,knownSize=-1,drag=-1;
    private float yaw=CustomDeviceEditorCamera.INITIAL_YAW_DEGREES,pitch=25,zoom=24,panX,panY;
    public CustomCraftingScreen(CustomCraftingMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title);this.inventory=inventory;imageWidth=CustomCraftingMenu.WIDTH;imageHeight=CustomCraftingMenu.HEIGHT;
    }
    @Override protected void init() {
        super.init();
        // Grow upward from the former inventory/footer baseline where the screen has enough room.
        topPos=Math.max(0,topPos-CustomCraftingMenu.EXTRA_HEIGHT/2);
    }
    private static Component text(String key){return Component.translatable(PREFIX+key);}
    private CustomDeviceDefinition definition(){return selected<0 || selected>=menu.definitions().size()?null:menu.definitions().get(selected);}
    private void refresh() {
        visible.clear();
        for(int i=0;i<menu.definitions().size();i++) {
            int type=CustomDeviceDefinition.DEVICE_TYPES.indexOf(menu.definitions().get(i).deviceType);
            if(type==selectedType)visible.add(i);
        }
        if(!visible.contains(selected)) {selected=visible.isEmpty()?-1:visible.getFirst();frame();}
        first=Math.clamp(first,0,Math.max(0,visible.size()-ROWS));knownSize=menu.definitions().size();
    }
    /** Refit after the server library becomes available; native models use their actual bone hierarchy. */
    public void serverAssetsReady() { frame(); }
    private void frame() {
        var definition=definition();yaw=CustomDeviceEditorCamera.initialYaw(definition!=null && definition.isGeckoAsset());pitch=25;costFirst=0;descriptionFirst=0;
        var frame=CustomDevicePreviewFraming.fit(definition,192,PREVIEW_HEIGHT-14,yaw,pitch);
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
            CustomEditorTheme.categoryTab(g,font,Component.translatable("screen.vsie.custom_turret_selector.filter."+TYPES[i]),
                    x+10+i*86,y+27,82,18,i==selectedType);
        }
        g.fill(x+10,y+52,x+134,y+52+CONTENT_HEIGHT,0xFF3D4249);
        for(int row=0;row<ROWS && first+row<visible.size();row++) {
            int index=visible.get(first+row),ry=y+53+row*ROW_HEIGHT;var definition=menu.definitions().get(index);
            if(index==selected)g.fill(x+11,ry,x+133,ry+23,0xFF626B75);
            CustomDeviceIcons.draw(g,definition,x+15,ry+3,16);
            g.drawString(font,font.plainSubstrByWidth(definition.name,92),x+36,ry+7,0xFFE4FAF7,false);
        }
        if(visible.isEmpty())g.drawWordWrap(font,text("empty"),x+16,y+61,112,0xFFAAC3C1);
        preview(g);
        renderDescription(g,x,y);
        g.drawString(font,Component.translatable("container.inventory"),x+12,y+INV_Y-13,0xFFAAC3C1,false);
        g.drawString(font,text("materials"),x+188,y+INV_Y-13,0xFFAAC3C1,false);
        // Slot backgrounds match the actual server menu positions exactly.
        for(var slot:menu.slots) {
            g.fill(x+slot.x-1,y+slot.y-1,x+slot.x+17,y+slot.y+17,0xFF1E242C);
            g.renderOutline(x+slot.x-1,y+slot.y-1,18,18,0xFF718091);
        }
        var costs=costs();costFirst=Math.clamp(costFirst,0,Math.max(0,costs.size()-3));
        for(int row=0;row<3 && costFirst+row<costs.size();row++) {
            var cost=costs.get(costFirst+row);int ry=y+INV_Y+row*19;
            g.renderItem(new ItemStack(cost.getKey()),x+188,ry);
            int have=CustomCraftingMenu.available(inventory,cost.getKey());
            g.drawString(font,font.plainSubstrByWidth(cost.getKey().getDescription().getString(),68),x+209,ry+4,0xFFE4FAF7,false);
            String amount=have+"/"+cost.getValue();
            g.drawString(font,amount,x+348-font.width(amount),ry+4,have>=cost.getValue()?0xFF9CD7C6:0xFFFF9696,false);
        }
        g.drawString(font,font.plainSubstrByWidth(text("consume_hint").getString(),242),x+12,y+imageHeight-11,0xFFAAC3C1,false);
        CustomEditorTheme.enabledButton(g,font,text("craft"),x+268,y+CRAFT_Y,80,20,canCraft());
    }
    /** Read-only text is drawn directly on the panel; scrolling reveals long Chinese descriptions. */
    private void renderDescription(GuiGraphics g,int x,int y) {
        g.fill(x+144,y+134,x+348,y+200,0xFF272A2F);
        g.drawString(font,text("description"),x+150,y+137,0xFFAAC3C1,false);
        var definition=definition();if(definition==null)return;
        var origin = definition.libraryOrigin();
        // Keep provenance visible above the scrollable description.
        for (int row = 0; row < origin.size(); row++)
            g.drawString(font, CustomDefinitionFolders.clipped(font, origin.get(row), 192),
                    x+150, y+149+row*font.lineHeight, 0xFFAAC3C1, false);
        var lines=font.split(Component.literal(definition.description),192);
        int rows=descriptionRows(definition);
        descriptionFirst=Math.clamp(descriptionFirst,0,Math.max(0,lines.size()-rows));
        for(int row=0;row<rows && descriptionFirst+row<lines.size();row++)
            g.drawString(font,lines.get(descriptionFirst+row),x+150,y+149+(origin.size()+row)*font.lineHeight,0xFFE4FAF7,false);
    }
    private int descriptionRows(CustomDeviceDefinition definition) {
        return Math.max(1, 46/font.lineHeight - definition.libraryOrigin().size());
    }
    private void preview(GuiGraphics g) {
        int x=leftPos+144,y=topPos+52,w=204,h=PREVIEW_HEIGHT;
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
        if(inside(mx,my,10,52,124,CONTENT_HEIGHT)) {
            int index=partIndexAt(my);
            if (index >= 0) {
                var part = menu.definitions().get(visible.get(index));
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(part.name));
                lines.addAll(part.libraryOrigin());
                g.renderTooltip(font, lines, Optional.empty(), mx, my);
            }
        }
        if(inside(mx,my,188,INV_Y,160,57)) {
            int index=costFirst+(my-topPos-INV_Y)/19;var costs=costs();
            if(index>=0 && index<costs.size())g.renderTooltip(font,new ItemStack(costs.get(index).getKey()),mx,my);
        }
    }
    /** Frame padding never selects an invisible seventh row after scrolling. */
    private int partIndexAt(double y) {
        int row=(int)Math.floor((y-topPos-53)/ROW_HEIGHT);
        return row>=0 && row<ROWS && first+row<visible.size()?first+row:-1;
    }
    private boolean inside(double x,double y,int bx,int by,int w,int h){return x>=leftPos+bx && x<leftPos+bx+w && y>=topPos+by && y<topPos+by+h;}
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0) {
            for(int i=0;i<4;i++)if(inside(x,y,10+i*86,27,82,18)){selectedType=i;first=0;refresh();return true;}
            if(inside(x,y,10,52,124,CONTENT_HEIGHT)) {
                int index=partIndexAt(y);
                if(index>=0){selected=visible.get(index);frame();}return true;
            }
            if(inside(x,y,268,CRAFT_Y,80,20)) {
                if(canCraft() && minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,selected);
                return true;
            }
        }
        if(inside(x,y,144,52,204,PREVIEW_HEIGHT) && button>=0 && button<=2){drag=button;return true;}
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
        if(sy==0)return super.mouseScrolled(x,y,sx,sy);
        if(inside(x,y,144,134,204,66)) {
            var definition=definition();
            if (definition != null) {
                int count = font.split(Component.literal(definition.description),192).size();
                descriptionFirst = Math.clamp(descriptionFirst+(sy<0?1:-1),0,Math.max(0,count-descriptionRows(definition)));
            }
            return true;
        }
        if(inside(x,y,144,52,204,PREVIEW_HEIGHT)){zoom=(float)Math.clamp(zoom*Math.pow(1.15,sy),.00001,4096);return true;}
        if(inside(x,y,10,52,124,CONTENT_HEIGHT)){first=Math.clamp(first+(sy<0?1:-1),0,Math.max(0,visible.size()-ROWS));return true;}
        if(inside(x,y,188,INV_Y,160,57)){costFirst=Math.clamp(costFirst+(sy<0?1:-1),0,Math.max(0,costs().size()-3));return true;}
        return super.mouseScrolled(x,y,sx,sy);
    }
}
