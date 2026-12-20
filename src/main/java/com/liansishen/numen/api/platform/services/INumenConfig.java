package com.liansishen.numen.api.platform.services;

public interface INumenConfig {

    String getProxy();

    void setProxy(String value);

    void save();
}
