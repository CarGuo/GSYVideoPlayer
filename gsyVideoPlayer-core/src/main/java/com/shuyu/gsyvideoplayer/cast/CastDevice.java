package com.shuyu.gsyvideoplayer.cast;

/** 17.0.0. Opaque renderer with stable identity scoped to one protocol. */
public final class CastDevice {

    private final String id;
    private final String name;
    private final String address;
    private final int port;
    private final String protocol;
    private final Object raw;

    public CastDevice(String id, String name, String address, int port, String protocol, Object raw) {
        this.id = id;
        this.name = name;
        this.address = address;
        this.port = port;
        this.protocol = protocol;
        this.raw = raw;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public int getPort() {
        return port;
    }

    public String getProtocol() {
        return protocol;
    }

    public Object getRaw() {
        return raw;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CastDevice)) return false;
        CastDevice that = (CastDevice) o;
        if (id != null ? !id.equals(that.id) : that.id != null) return false;
        return protocol != null ? protocol.equals(that.protocol) : that.protocol == null;
    }

    @Override
    public int hashCode() {
        int result = id != null ? id.hashCode() : 0;
        result = 31 * result + (protocol != null ? protocol.hashCode() : 0);
        return result;
    }

    @Override
    public String toString() {
        return "CastDevice{" + protocol + ":" + name + "@" + address + ":" + port + "}";
    }
}
