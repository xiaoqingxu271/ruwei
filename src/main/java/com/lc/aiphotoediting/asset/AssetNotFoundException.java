package com.lc.aiphotoediting.asset;

public class AssetNotFoundException extends RuntimeException {

    public AssetNotFoundException() {
        super("素材不存在");
    }

    public AssetNotFoundException(String message) {
        super(message);
    }
}
