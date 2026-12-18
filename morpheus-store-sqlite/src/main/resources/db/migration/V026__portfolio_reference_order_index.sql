-- A page of the references of a portfolio is read in the order of the reference identities, and the references of a
-- portfolio are counted. The index delivers that order under the portfolio filter, so a page stops after its limit
-- instead of sorting every reference of the portfolio, and the count walks the index without reading the table. The
-- identity is the text of a lowercase UUIDv7, which sorts as the identity compares for every identity generated
-- before the year 6429.
CREATE INDEX idx_portfolio_reference_order
    ON portfolio_cross_project_references(portfolio_id, id);
