package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.content.aeroie_custom.crafting.CustomCraftingCatalog;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.Consumer;

/** Recipe controls live inside the device information panel and share its clipping and scrolling. */
final class CustomInlineCrafting {
    interface FieldFactory { EditBox create(int x,int y,int width,int limit); }
    private record Row(EditBox item, EditBox count) { }
    private final Font font;
    private final FieldFactory create;
    private final Consumer<EditBox> remove;
    private final List<Row> rows=new ArrayList<>();
    private CustomDeviceDefinition owner;
    private int x,y,width;
    private Component error=Component.empty();
    CustomInlineCrafting(Font font,FieldFactory create,Consumer<EditBox> remove) {
        this.font=font;this.create=create;this.remove=remove;
    }
    void load(CustomDeviceDefinition definition) {
        if(owner==definition)return;
        for(var row:rows){remove.accept(row.item);remove.accept(row.count);}rows.clear();
        owner=definition;
        if(owner!=null)for(var row:owner.crafting.ingredients)add(row.item(),Integer.toString(row.count()));
    }
    private void add(String item,String count) {
        EditBox id=create.create(0,0,80,256),amount=create.create(0,0,40,4);
        id.setValue(item);amount.setValue(count);
        amount.setFilter(value->value.chars().allMatch(Character::isDigit));
        rows.add(new Row(id,amount));
    }
    boolean contains(EditBox field){return rows.stream().anyMatch(row->row.item==field||row.count==field);}
    int height(){return 118+rows.size()*24;}
    void layout(int x,int y,int width,boolean visible) {
        this.x=x;this.y=y;this.width=width;
        for(int i=0;i<rows.size();i++) {
            var row=rows.get(i);int py=y+84+i*24;
            row.item.setX(x);row.item.setY(py);row.item.setWidth(Math.max(40,width-82));
            row.count.setX(x+width-76);row.count.setY(py);row.count.setWidth(48);
            row.item.visible=row.count.visible=visible;
        }
    }
    void apply(CustomDeviceDefinition definition) {
        if(definition==null||definition!=owner)return;
        var ingredients=new ArrayList<CustomCraftingSpec.Ingredient>();
        for(var row:rows)ingredients.add(new CustomCraftingSpec.Ingredient(row.item.getValue().trim(),Integer.parseInt(row.count.getValue())));
        definition.crafting.ingredients=ingredients;
        definition.crafting.normalizeAndValidate();CustomCraftingCatalog.validateItems(definition);
    }
    private static Component text(String key){return Component.translatable("screen.vsie.custom_crafting."+key);}
    void draw(GuiGraphics g) {
        if(owner==null)return;
        g.drawString(font,text("configure"),x,y,0xFF87CEFA,false);
        CustomDeviceIcons.draw(g,owner,x,y+20,36);
        CustomEditorTheme.buttonWithLabel(g,font,text("browse"),x+44,y+20,width-44,18,false);
        CustomEditorTheme.buttonWithLabel(g,font,text("default_icon"),x+44,y+44,width-44,18,false);
        g.drawString(font,text("item_id"),x,y+70,0xFFAAC3C1,false);
        g.drawString(font,text("count"),x+width-76,y+70,0xFFAAC3C1,false);
        for(int i=0;i<rows.size();i++)CustomEditorTheme.buttonWithLabel(g,font,Component.literal("-"),x+width-22,y+84+i*24,20,18,false);
        CustomEditorTheme.enabledButton(g,font,Component.literal("+"),x,y+86+rows.size()*24,24,18,rows.size()<CustomCraftingSpec.MAX_ROWS);
        if(!error.getString().isEmpty())g.drawString(font,font.plainSubstrByWidth(error.getString(),width-32),x+30,y+91+rows.size()*24,0xFFFF7777,false);
    }
    private boolean hit(double px,double py,int bx,int by,int w,int h){return px>=bx&&px<bx+w&&py>=by&&py<by+h;}
    boolean click(double px,double py) {
        if(owner==null)return false;
        if(hit(px,py,x+44,y+20,width-44,18)){browse();return true;}
        if(hit(px,py,x+44,y+44,width-44,18)){owner.crafting.iconPng="";owner.crafting.iconName="";error=Component.empty();return true;}
        for(int i=0;i<rows.size();i++)if(hit(px,py,x+width-22,y+84+i*24,20,18)) {
            var row=rows.remove(i);remove.accept(row.item);remove.accept(row.count);layout(x,y,width,true);return true;
        }
        if(hit(px,py,x,y+86+rows.size()*24,24,18)) {
            if(rows.size()<CustomCraftingSpec.MAX_ROWS){add("minecraft:iron_ingot","1");layout(x,y,width,true);}return true;
        }
        return false;
    }
    private void browse() {
        // Only the chosen PNG bytes enter the portable definition; original files remain untouched.
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
            var filters=stack.mallocPointer(1);filters.put(0,stack.UTF8("*.png"));
            String path=org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(text("browse").getString(),null,filters,"PNG",false);
            if(path==null)return;
            var selected=java.nio.file.Path.of(path);
            if(java.nio.file.Files.size(selected)>CustomCraftingSpec.MAX_ICON_BYTES)throw new IllegalArgumentException(text("invalid_png").getString());
            byte[] bytes=java.nio.file.Files.readAllBytes(selected);
            String encoded=Base64.getEncoder().encodeToString(bytes);CustomCraftingSpec.validatePng(encoded);
            try(var image=com.mojang.blaze3d.platform.NativeImage.read(new java.io.ByteArrayInputStream(bytes))) {
                if(image.getWidth()<1)throw new IllegalArgumentException(text("invalid_png").getString());
            }
            owner.crafting.iconPng=encoded;owner.crafting.iconName=selected.getFileName().toString();error=Component.empty();
        } catch(Exception exception){error=Component.literal(exception.getMessage()==null?"Invalid PNG":exception.getMessage());}
    }
}
