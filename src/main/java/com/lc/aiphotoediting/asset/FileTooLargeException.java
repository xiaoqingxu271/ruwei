package com.lc.aiphotoediting.asset;

public class FileTooLargeException extends RuntimeException {

    public FileTooLargeException() {
        super("文件超过 20 MB 上限");
    }
}
