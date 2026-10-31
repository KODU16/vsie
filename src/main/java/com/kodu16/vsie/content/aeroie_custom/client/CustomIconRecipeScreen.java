package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingCatalog;
import com.kodu16.vsie.foundation.client.CrispScreen;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Edits a draft: cancel leaves the definition untouched and apply validates every visible or scrolled row. */
public final class CustomIconRecipeScreen extends CrispScreen {
    private static final int ROW = 24;
    private static final class DraftRow {
        String item, count;
        DraftRow(String item, String count) { this.item=item; this.count=count; }
    }
    private final Screen parent;
    private final CustomDeviceDefinition draft;
    private final Consumer<CustomCraftingSpec> onApply;
    private final List<DraftRow> rows = new ArrayList<>();
    private int left, top, panelWidth, panelHeight, first;
    private EditBox path;
    private String loadedPath = "";
    private Component status = Component.empty();
    public CustomIconRecipeScreen(Screen parent, CustomDeviceDefinition definition, Consumer<CustomCraftingSpec> onApply) {
        super(text("configure")); this.parent=parent; this.draft=definition.copy(); this.onApply=onApply;
        for (var row : draft.crafting.ingredients) rows.add(new DraftRow(row.item(), Integer.toString(row.count())));
    }
    private static Component text(String key) { return Component.translatable("screen.vsie.custom_crafting."+key); }
    private int visibleRows() { return Math.max(1,(panelHeight-192)/ROW); }
    @Override protected void init() {
        panelWidth=Math.min(540,width-20); panelHeight=Math.min(368,height-20);
        left=(width-panelWidth)/2;top=(height-panelHeight)/2;
        first=Math.clamp(first,0,Math.max(0,rows.size()-visibleRows()));
        String previous=path==null?"":path.getValue();
        path=field(left+80,top+48,panelWidth-180,previous,1024);
        path.setHint(text("png_path"));
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("browse"), b -> browse())
                .bounds(left+panelWidth-90,top+48,76,20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("load_png"), b -> loadPng(path.getValue()))
                .bounds(left+80,top+76,76,20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("default_icon"), b -> {
            draft.crafting.iconPng="";draft.crafting.iconName="";loadedPath="";path.setValue("");status=Component.empty();
        }).bounds(left+164,top+76,100,20).build());
        for (int i=0;i<visibleRows() && first+i<rows.size();i++) {
            int index=first+i,y=top+122+i*ROW;DraftRow row=rows.get(index);
            EditBox id=field(left+40,y,panelWidth-182,row.item,256);
            id.setResponder(value -> row.item=value);
            EditBox amount=field(left+panelWidth-130,y,66,row.count,4);
            amount.setFilter(value -> value.chars().allMatch(Character::isDigit));
            amount.setResponder(value -> row.count=value);
            addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.literal("-"), b -> { rows.remove(index);rebuildWidgets(); })
                    .bounds(left+panelWidth-52,y,36,20).build());
        }
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.literal("+"), b -> {
            if(rows.size()>=CustomCraftingSpec.MAX_ROWS)return;
            rows.add(new DraftRow("minecraft:iron_ingot","1"));first=Math.max(0,rows.size()-visibleRows());rebuildWidgets();
        }).bounds(left+14,top+panelHeight-62,30,20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(text("apply"), b -> apply())
                .bounds(left+panelWidth-176,top+panelHeight-32,76,20).build());
        addRenderableWidget(CustomEditorTheme.buttonBuilder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(left+panelWidth-92,top+panelHeight-32,76,20).build());
    }
    private EditBox field(int x,int y,int w,String value,int max) {
        EditBox field=new CustomEditorEditBox(font,x,y,w,20,Component.empty());
        field.setMaxLength(max);field.setValue(value);return addRenderableWidget(field);
    }
    private void browse() {
        // Native PNG selection is explicit; only the selected bytes are embedded into the definition.
        try (MemoryStack stack=MemoryStack.stackPush()) {
            var filters=stack.mallocPointer(1);filters.put(0,stack.UTF8("*.png"));
            String chosen=TinyFileDialogs.tinyfd_openFileDialog(text("browse").getString(),
                    path.getValue().isBlank()?null:path.getValue(),filters,"PNG",false);
            if(chosen!=null){path.setValue(chosen);loadPng(chosen);}
        } catch(RuntimeException e){status=Component.literal(e.getMessage()==null?e.toString():e.getMessage());}
    }
    private boolean loadPng(String name) {
        try {
            Path selected=Path.of(name);
            if(!name.toLowerCase(Locale.ROOT).endsWith(".png") || !Files.isRegularFile(selected)
                    || Files.size(selected)>CustomCraftingSpec.MAX_ICON_BYTES)throw new IOException(text("invalid_png").getString());
            byte[] bytes=Files.readAllBytes(selected);String encoded=Base64.getEncoder().encodeToString(bytes);
            CustomCraftingSpec.validatePng(encoded);
            // Decode now so a malformed PNG is rejected while the user can still fix the selection.
            try(var image=NativeImage.read(new ByteArrayInputStream(bytes))) {
                if(image.getWidth()<1)throw new IOException(text("invalid_png").getString());
            }
            draft.crafting.iconPng=encoded;draft.crafting.iconName=selected.getFileName().toString();loadedPath=name;status=Component.empty();
            return true;
        } catch(IOException|IllegalArgumentException e){status=Component.literal(e.getMessage()==null?e.toString():e.getMessage());return false;}
    }
    private void apply() {
        try {
            // Applying a manually entered path also loads it; a failed load keeps the draft window open.
            if (!path.getValue().isBlank() && !path.getValue().equals(loadedPath) && !loadPng(path.getValue())) return;
            var ingredients=new ArrayList<CustomCraftingSpec.Ingredient>();
            for(var row:rows)ingredients.add(new CustomCraftingSpec.Ingredient(row.item,Integer.parseInt(row.count)));
            draft.crafting.ingredients=ingredients;draft.crafting.normalizeAndValidate();CustomCraftingCatalog.validateItems(draft);
            onApply.accept(draft.crafting);minecraft.setScreen(parent);
        } catch(IllegalArgumentException e){status=Component.literal(e.getMessage()==null?e.toString():e.getMessage());}
    }
    @Override public void render(GuiGraphics g,int mx,int my,float tick) {
        renderBackground(g,mx,my,tick);CustomEditorTheme.panel(g,left,top,panelWidth,panelHeight);
        g.drawString(font,title,left+14,top+14,0xFF87CEFA,false);
        g.fill(left+13,top+37,left+67,top+91,0xFF272A2F);CustomDeviceIcons.draw(g,draft,left+16,top+40,48);
        g.drawString(font,text("icon"),left+80,top+32,0xFFE4FAF7,false);
        g.drawString(font,font.plainSubstrByWidth(draft.crafting.iconName.isEmpty()?text("using_default").getString():draft.crafting.iconName,
                Math.max(1,panelWidth-286)),left+274,top+82,0xFFAAC3C1,false);
        g.drawString(font,text("item_id"),left+40,top+108,0xFFAAC3C1,false);
        g.drawString(font,text("count"),left+panelWidth-130,top+108,0xFFAAC3C1,false);
        for(int i=0;i<visibleRows() && first+i<rows.size();i++)
            g.drawString(font,Integer.toString(first+i+1),left+16,top+128+i*ROW,0xFFAAC3C1,false);
        g.drawString(font,text("default_recipe"),left+52,top+panelHeight-56,0xFFAAC3C1,false);
        g.drawString(font,font.plainSubstrByWidth(status.getString(),Math.max(1,panelWidth-194)),left+14,top+panelHeight-25,0xFFFF8D8D,false);
        super.render(g,mx,my,tick);
        if(!status.getString().isEmpty() && mx<left+panelWidth-180 && my>=top+panelHeight-35)g.renderTooltip(font,status,mx,my);
    }
    @Override public boolean mouseScrolled(double x,double y,double sx,double sy) {
        if(y>=top+118 && y<top+panelHeight-65){first=Math.clamp(first+(sy<0?1:-1),0,Math.max(0,rows.size()-visibleRows()));rebuildWidgets();return true;}
        return super.mouseScrolled(x,y,sx,sy);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
}
