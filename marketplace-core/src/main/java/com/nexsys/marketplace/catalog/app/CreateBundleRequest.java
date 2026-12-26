package com.nexsys.marketplace.catalog.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Alta de un bundle sobre un producto (WF-10). */
public record CreateBundleRequest(@NotBlank @Size(max = 160) String name) {
}
