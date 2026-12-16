# These names are stored in SharedPreferences and read back with Enum.valueOf.
# Keeping only valueOf() is not enough: R8 rewrites that method and renames the constants.
-keep enum com.it_nomads.fluttersecurestorage.ciphers.KeyCipherAlgorithm {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final com.it_nomads.fluttersecurestorage.ciphers.KeyCipherAlgorithm *;
}
-keep enum com.it_nomads.fluttersecurestorage.ciphers.StorageCipherAlgorithm {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final com.it_nomads.fluttersecurestorage.ciphers.StorageCipherAlgorithm *;
}
