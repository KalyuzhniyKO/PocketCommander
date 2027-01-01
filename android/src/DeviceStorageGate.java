package com.pocketcommander.mobile;
import java.util.Objects;

/** Unreadable/stale ciphertext is not an empty store; no writes until valid load. */
final class DeviceStorageGate {
    private boolean readable;
    private String snapshot;
    boolean readable(){return readable;}
    void block(){readable=false;}
    void loaded(String ciphertext){snapshot=ciphertext;readable=true;}
    boolean mayWrite(String current){return readable&&Objects.equals(snapshot,current);}
    boolean mayCreateKey(){return readable&&snapshot==null;}
    void saved(String ciphertext){if(!readable||ciphertext==null)throw new IllegalStateException();snapshot=ciphertext;}
}
