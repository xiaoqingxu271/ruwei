package com.lc.aiphotoediting.session.dto;

import com.lc.aiphotoediting.asset.dto.AssetOut;

import java.util.List;

public record SelectionOut(int revision, AssetOut mask, List<MarkerOut> markers) {
}
