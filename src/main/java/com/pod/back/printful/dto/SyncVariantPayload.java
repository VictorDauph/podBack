package com.pod.back.printful.dto;

import java.util.List;

public record SyncVariantPayload(
        long variantId,
        String retailPrice,
        List<SyncVariantFilePayload> files
) {
}
