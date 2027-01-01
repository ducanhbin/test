package com.guardianvillager.client;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
public final class ExtractionSmoke {
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("svbk-bundle-");
        Path exe=ExternalBridge.extractBundle(root);
        for(String f:new String[]{"SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav"}) {
            byte[] original=Files.readAllBytes(root.resolve(f));
            if(original.length<1000)throw new AssertionError("Truncated "+f);
            ExternalBridge.extractBundle(root);
            if(!Arrays.equals(original,Files.readAllBytes(root.resolve(f))))throw new AssertionError("Changed "+f);
        }
        Path asset=root.resolve("svbk-assets.bin");Files.write(asset,new byte[]{1,2,3});
        ExternalBridge.extractBundle(root);
        if(Files.size(asset)<1_000_000)throw new AssertionError("Hybrion did not repair local asset");
        if(!Files.isRegularFile(exe))throw new AssertionError("No EXE");
        System.out.println("PASS embedded EXE, textures, WAV extraction and idempotent digest check");
    }
}
