// INotBeAidlInterface.aidl
package net.cachefiles.walleye;

// Declare any non-default types here with import statements

interface INotBeAidlInterface {
    /**
     * Demonstrates some basic types that you can use as parameters
     * and return values in AIDL.
     */
    void basicTypes(int anInt, long aLong, boolean aBoolean, float aFloat,
            double aDouble, String aString);
    String nameServer();
    boolean connected();
    void setIpv6(boolean enable);
    void setIpv4(boolean enable);
    void resetRoute(int mode);
    void addRoute(String network, int prefix);
}
