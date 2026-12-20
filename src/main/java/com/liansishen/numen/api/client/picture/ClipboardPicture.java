package com.liansishen.numen.api.client.picture;

import com.liansishen.numen.api.agent.provider.Picture;

/**
 * 剪贴板图片读取接口（1.7.10 环境无 JNA 依赖，默认返回 {@code null}，仅保留接口契约）。
 */
public interface ClipboardPicture {

    ClipboardPicture HERE = () -> null;

    Picture read();
}
