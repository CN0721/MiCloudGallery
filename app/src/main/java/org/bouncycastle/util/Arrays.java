package org.bouncycastle.util;

/**
 * smbj 的 NtlmV2Functions 只用到 BouncyCastle 的 Arrays.copyOfRange 一个工具方法。
 * 这里不引入完整 BouncyCastle（约 8MB jar），改用 JceSecurityProvider 并提供这个最小实现。
 */
public final class Arrays {
    private Arrays() {}

    public static byte[] copyOfRange(byte[] original, int from, int to) {
        int newLength = to - from;
        if (newLength < 0) throw new IllegalArgumentException(from + " > " + to);
        byte[] copy = new byte[newLength];
        System.arraycopy(original, from, copy, 0, Math.min(original.length - from, newLength));
        return copy;
    }
}
