package com.lc.aiphotoediting.run;

public class RunNotFoundException extends RuntimeException {

    public RunNotFoundException() {
        super("任务不存在");
    }
}
