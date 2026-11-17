package com.codedojo.judge.model;

/** 用户代码的判题结果。 */
public enum Verdict {
    AC,
    WA,
    TLE,
    CE,
    RE,
    /** 内存超限。 */
    MLE,
    /** 输出超限。 */
    OLE,
    /** 工作目录写入超限：判题目录的总占用（字节数或文件条目数）超过上限，看门狗终止了进程。 */
    DLE
}
