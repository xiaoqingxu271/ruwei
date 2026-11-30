-- 批次是历史记录：源素材被删除时不要静默清空逐项结果。
-- 未来若开放素材删除，需要先处理引用它的 batch_items（或改为快照 + SET NULL）。
ALTER TABLE batch_items DROP FOREIGN KEY fk_batch_items_asset;

ALTER TABLE batch_items
    ADD CONSTRAINT fk_batch_items_asset
        FOREIGN KEY (asset_id) REFERENCES assets (id) ON DELETE RESTRICT;
