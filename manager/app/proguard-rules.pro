# Protobuf
-shrinkunusedprotofields

# Commons-compress
-dontwarn com.github.luben.zstd.**

# ────────────────────────── 反破解 / 反分析 ──────────────────────────
# 抹掉日志的实现体：release 包里不留下任何可供参考的运行痕迹
# （签名校验、卡密、隐身这些路径上的 tag / 提示本来就会帮破解者定位关键方法）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# 崩溃栈里不暴露原始文件名
-renamesourcefileattribute SourceFile
