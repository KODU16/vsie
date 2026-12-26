package com.kodu16.vsie.content.aeroie_custom;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.io.IOException;
import java.util.Arrays;

/** Rebase native pivots without moving rest geometry or modifying the external source file. */
public final class CustomNativePivotGeometry {
    private CustomNativePivotGeometry() { }
    public static String signature(CustomDeviceDefinition definition) {
        if(!definition.isGeckoAsset())return "";
        StringBuilder value=new StringBuilder();
        for(var bone:definition.bones)if(bone.nativePivotOverride)
            value.append(bone.id).append(Arrays.toString(bone.position)).append(Arrays.toString(bone.pivot));
        if(value.isEmpty())return "";
        try {return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException exception){throw new IllegalStateException(exception);}
    }
    public static JsonObject geometry(Path path,CustomDeviceDefinition definition) throws IOException {
        var geometry=CustomGeckoAsset.readGeometry(path,!"decoration".equals(definition.deviceType));
        if(signature(definition).isEmpty())return geometry;
        for(var entry:geometry.getAsJsonArray("bones")) {
            var raw=entry.getAsJsonObject();var bone=definition.findBone(raw.get("name").getAsString());
            if(bone==null)continue;
            float[] shift=new float[3];var ancestor=bone;
            for(int depth=0;ancestor!=null && depth<definition.bones.size();depth++) {
                if(ancestor.nativePivotOverride)for(int axis=0;axis<3;axis++)shift[axis]+=ancestor.position[axis]*16*(axis==0?-1:1);
                ancestor=definition.findBone(ancestor.parent);
            }
            if(bone.nativePivotOverride) {
                var pivot=new com.google.gson.JsonArray();
                for(int axis=0;axis<3;axis++)pivot.add(bone.pivot[axis]*16*(axis==0?-1:1)+shift[axis]);
                raw.add("pivot",pivot);
            } else shift(raw,"pivot",shift);
            if(raw.has("cubes"))for(var cube:raw.getAsJsonArray("cubes")) {
                var object=cube.getAsJsonObject();shift(object,"origin",shift);shift(object,"pivot",shift);
            }
        }
        return geometry;
    }
    private static void shift(JsonObject object,String key,float[] shift) {
        if(!object.has(key))return;
        var values=object.getAsJsonArray(key);
        for(int axis=0;axis<3;axis++)values.set(axis,new com.google.gson.JsonPrimitive(values.get(axis).getAsFloat()+shift[axis]));
    }
}
