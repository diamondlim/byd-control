package com.hermes.mirrorauto;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

/* loaded from: classes.dex */
public final class AdbClient {
    private static final int AUTH_PUBKEY = 3;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_TOKEN = 1;
    private static final int A_AUTH = 1213486401;
    private static final int A_CLSE = 1163086915;
    private static final int A_CNXN = 1314410051;
    private static final int A_OKAY = 1497451343;
    private static final int A_OPEN = 1313165391;
    private static final int A_WRTE = 1163154007;
    private static final String COMMENT = "micfix@unit";
    private static final int MAXDATA = 4096;
    private static final int VERSION = 16777216;
    private DataInputStream in;
    private KeyPair keyPair;
    private final StringBuilder log = new StringBuilder();
    private int nextLocalId = AUTH_TOKEN;
    private OutputStream out;
    private Socket socket;

    public String getLog() {
        return this.log.toString();
    }

    private void note(String str) {
        this.log.append(str).append('\n');
    }

    public synchronized KeyPair keys(Context context) throws Exception {
        KeyPair keyPair = this.keyPair;
        if (keyPair != null) {
            return keyPair;
        }
        SharedPreferences sharedPreferences = context.getSharedPreferences("adbkey2", 0);
        String string = sharedPreferences.getString("priv", null);
        String string2 = sharedPreferences.getString("pub", null);
        if (string != null && string2 != null) {
            KeyPair keyPair2 = new KeyPair(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.decode(string2, AUTH_SIGNATURE))), KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(string, AUTH_SIGNATURE))));
            this.keyPair = keyPair2;
            return keyPair2;
        }
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        this.keyPair = keyPairGenerator.generateKeyPair();
        sharedPreferences.edit().putString("priv", Base64.encodeToString(this.keyPair.getPrivate().getEncoded(), AUTH_SIGNATURE)).putString("pub", Base64.encodeToString(this.keyPair.getPublic().getEncoded(), AUTH_SIGNATURE)).apply();
        return this.keyPair;
    }

    private static byte[] publicKeyBlob(RSAPublicKey rSAPublicKey) {
        BigInteger modulus = rSAPublicKey.getModulus();
        BigInteger publicExponent = rSAPublicKey.getPublicExponent();
        BigInteger shiftLeft = BigInteger.ONE.shiftLeft(32);
        long longValue = modulus.modInverse(shiftLeft).negate().mod(shiftLeft).longValue();
        BigInteger mod = BigInteger.ONE.shiftLeft(MAXDATA).mod(modulus);
        ByteBuffer order = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        order.putInt(524);
        order.putInt((int) longValue);
        order.put(le256(modulus));
        order.put(le256(mod));
        order.putInt(publicExponent.intValue());
        return order.array();
    }

    private static byte[] le256(BigInteger bigInteger) {
        byte[] byteArray = bigInteger.toByteArray();
        byte[] bArr = new byte[256];
        int min = Math.min(byteArray.length, 256);
        for (int i = 0; i < min; i += AUTH_TOKEN) {
            bArr[i] = byteArray[(byteArray.length - 1) - i];
        }
        return bArr;
    }

    private void send(int i, int i2, int i3, byte[] bArr) throws IOException {
        int length = bArr == null ? 0 : bArr.length;
        int i4 = 0;
        for (int i5 = 0; i5 < length; i5 += AUTH_TOKEN) {
            i4 += bArr[i5] & 255;
        }
        ByteBuffer order = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        order.putInt(i).putInt(i2).putInt(i3).putInt(length).putInt(i4).putInt(~i);
        this.out.write(order.array());
        if (length > 0) {
            this.out.write(bArr);
        }
        this.out.flush();
    }

    private static final class Packet {
        int a0;
        int a1;
        int cmd;
        byte[] data;

        private Packet() {
        }
    }

    private Packet read() throws IOException {
        byte[] bArr = new byte[24];
        this.in.readFully(bArr);
        ByteBuffer order = ByteBuffer.wrap(bArr).order(ByteOrder.LITTLE_ENDIAN);
        Packet packet = new Packet();
        packet.cmd = order.getInt();
        packet.a0 = order.getInt();
        packet.a1 = order.getInt();
        int i = order.getInt();
        order.getInt();
        if ((~order.getInt()) != packet.cmd) {
            throw new IOException("bad packet magic");
        }
        if (i > 0 && i <= 1048576) {
            packet.data = new byte[i];
            this.in.readFully(packet.data);
        } else {
            packet.data = new byte[0];
        }
        return packet;
    }

    private static String str(byte[] bArr) {
        if (bArr == null) {
            return "";
        }
        int length = bArr.length;
        int i = 0;
        while (true) {
            if (i >= bArr.length) {
                break;
            }
            if (bArr[i] != 0) {
                i += AUTH_TOKEN;
            } else {
                length = i;
                break;
            }
        }
        return new String(bArr, 0, length);
    }

    public synchronized boolean connect(Context context, long j) throws Exception {
        Packet read = null;
        KeyPair keys = keys(context);
        Socket socket = new Socket();
        this.socket = socket;
        socket.connect(new InetSocketAddress("127.0.0.1", 5555), 5000);
        this.socket.setSoTimeout(1000);
        this.in = new DataInputStream(this.socket.getInputStream());
        this.out = this.socket.getOutputStream();
        note("connected to adbd");
        send(A_CNXN, VERSION, MAXDATA, "host::\u0000".getBytes("UTF-8"));
        boolean z = false;
        boolean z2 = false;
        while (System.currentTimeMillis() < j) {
            try {
                read = read();
            } catch (SocketTimeoutException e) {
                continue;
            }
            if (read == null) {
                continue;
            }
            if (read.cmd == A_CNXN) {
                note("authorised: " + str(read.data));
                this.socket.setSoTimeout(15000);
                return true;
            }
            if (read.cmd == A_AUTH) {
                if (read.a0 == AUTH_TOKEN) {
                    Signature signature = Signature.getInstance("SHA1withRSA");
                    signature.initSign(keys.getPrivate());
                    signature.update(read.data);
                    send(A_AUTH, AUTH_SIGNATURE, 0, signature.sign());
                    note("sent signature");
                    if (!z2) {
                        send(A_AUTH, AUTH_PUBKEY, 0, ((Base64.encodeToString(publicKeyBlob((RSAPublicKey) keys.getPublic()), AUTH_SIGNATURE) + " " + COMMENT) + "\u0000").getBytes("UTF-8"));
                        note("sent public key — waiting for the Allow dialog");
                        z = true;
                        z2 = z;
                    } else {
                        z = true;
                    }
                }
            } else {
                note("unexpected packet: 0x" + Integer.toHexString(read.cmd));
            }
        }
        if (z) {
            note("timed out waiting for authorisation");
        }
        return false;
    }

    public synchronized String exec(String str, int i) throws Exception {
        int i2 = this.nextLocalId;
        this.nextLocalId = i2 + AUTH_TOKEN;
        int i3 = 0;
        send(A_OPEN, i2, 0, ("exec:" + str + "\u0000").getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        long currentTimeMillis = System.currentTimeMillis() + i;
        while (System.currentTimeMillis() < currentTimeMillis) {
            try {
                Packet read = read();
                if (read.a1 != 0 && (i3 == 0 || read.a1 == i3)) {
                    if (read.cmd == A_OKAY) {
                        i3 = read.a0;
                    } else if (read.cmd == A_WRTE) {
                        int i4 = read.a0;
                        sb.append(str(read.data));
                        send(A_OKAY, i2, read.a0, null);
                        i3 = i4;
                    } else if (read.cmd == A_CLSE) {
                        send(A_CLSE, i2, read.a0, null);
                        return sb.toString().trim();
                    }
                }
            } catch (SocketTimeoutException e) {
            }
        }
        return sb.toString().trim();
    }

    public synchronized void close() {
        try {
            Socket socket = this.socket;
            if (socket != null) {
                socket.close();
            }
        } catch (IOException e) {
        }
        this.socket = null;
    }
}
