package io.github.clamentos.gattoslab.utils;

///
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;

///..
import java.lang.reflect.Array;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.locks.ReentrantLock;

///..
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

///
@SuppressWarnings("unchecked")
@NoArgsConstructor(access = AccessLevel.PRIVATE)

///
public final class Hasher {

    ///
    private static final Pair<ReentrantLock, MessageDigest>[] DIGESTERS;

    ///
    static {

        final int parallelism = GenericUtils.CPU_THREAD_COUNT;
        DIGESTERS = (Pair<ReentrantLock, MessageDigest>[])Array.newInstance(Pair.class, parallelism);

        try {

            for(int i = 0; i < parallelism; i++) {

                DIGESTERS[i] = new Pair<>(new ReentrantLock(), MessageDigest.getInstance("SHA3-512"));
            }
        }

        catch(final NoSuchAlgorithmException exc) {

            LoggerRoot.logStderr("Could not initialize hasher", exc);
            System.exit(1);
        }
    }

    ///
    public static byte[] hash(final byte[] data) {

        final Pair<ReentrantLock, MessageDigest> digester = DIGESTERS[(int)Thread.currentThread().threadId() % DIGESTERS.length];
        final ReentrantLock lock = digester.getA();

        lock.lock();
        final byte[] hash = digester.getB().digest(data);
        lock.unlock();

        return hash;
    }

    ///
}
