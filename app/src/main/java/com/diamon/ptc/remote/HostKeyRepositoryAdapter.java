package com.diamon.ptc.remote;

import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.UserInfo;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Adaptador de {@link HostKeyStore} para JSch.
 *
 * <p>Se usa tanto en el transporte principal como en el transporte Git por SSH:
 * una sola política de confianza para toda la app.
 */
public final class HostKeyRepositoryAdapter implements HostKeyRepository {

    private final HostKeyStore store;
    private final int port;
    private final AtomicReference<String> pendingTrust;
    private volatile HostKeyStore.Decision lastDecision;

    public HostKeyRepositoryAdapter(HostKeyStore store, int port, AtomicReference<String> pendingTrust) {
        this.store = store;
        this.port = port;
        this.pendingTrust = pendingTrust == null ? new AtomicReference<>() : pendingTrust;
    }

    public HostKeyStore.Decision lastDecision() {
        return lastDecision;
    }

    public void trustFingerprint(String fingerprint) {
        pendingTrust.set(fingerprint);
    }

    @Override
    public int check(String host, byte[] key) {
        HostKeyStore.Decision decision = store.check(host, port, key);
        lastDecision = decision;
        if (decision.status == HostKeyStore.STATUS_OK) {
            return OK;
        }
        String pending = pendingTrust.get();
        if (decision.status == HostKeyStore.STATUS_UNKNOWN
                && pending != null
                && pending.equals(decision.fingerprint)) {
            store.trust(host, port, decision.fingerprint);
            pendingTrust.compareAndSet(pending, null);
            return OK;
        }
        return decision.status == HostKeyStore.STATUS_CHANGED ? CHANGED : NOT_INCLUDED;
    }

    @Override
    public void add(HostKey hostkey, UserInfo ui) {
        // La confianza se gestiona en check() para que quede registrada la
        // huella exacta que aprobó el usuario.
    }

    @Override
    public void remove(String host, String type) {
        store.forget(host, port);
    }

    @Override
    public void remove(String host, String type, byte[] key) {
        store.forget(host, port);
    }

    @Override
    public String getKnownHostsRepositoryID() {
        return "cpic-remote";
    }

    @Override
    public HostKey[] getHostKey() {
        return new HostKey[0];
    }

    @Override
    public HostKey[] getHostKey(String host, String type) {
        return new HostKey[0];
    }
}
