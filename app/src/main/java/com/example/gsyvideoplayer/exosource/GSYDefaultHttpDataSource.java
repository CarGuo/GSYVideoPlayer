/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.example.gsyvideoplayer.exosource;

import java.util.HashMap;
import java.util.Map;

/** 16.0.0：内部配置不属于 HTTP 请求头。每次替换工厂默认值时过滤，保留调用方原始 Map。 */
final class GSYDefaultHttpDataSource {
    private GSYDefaultHttpDataSource() {}

    static Map<String, String> requestHeaders(Map<String, String> properties) {
        Map<String, String> headers = new HashMap<>();
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            // ExoSourceManager 的配置项不属于 HTTP 请求头。
            if (entry.getKey() != null && entry.getValue() != null
                    && !"allowCrossProtocolRedirects".equalsIgnoreCase(entry.getKey())) {
                headers.put(entry.getKey(), entry.getValue());
            }
        }
        return headers;
    }
}
