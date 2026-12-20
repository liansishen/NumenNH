package com.liansishen.numen.api.permission;

import java.util.List;
import java.util.UUID;

public record ConsentRequest(long id, UUID companion, List<ConsentItem> items, long expiresAtGameTime) {

    public ConsentRequest {
        items = List.copyOf(items);
    }
}
