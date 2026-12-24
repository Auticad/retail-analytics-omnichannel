// Query Power Query (M) da incollare nell'Editor avanzato di Power BI Desktop.
// Sorgente: driver ODBC di MySQL (fase 1). Il connettore MySQL nativo funziona in Desktop ma non nel
// gateway dati locale, quindi tutte le query usano Odbc.Query con la stessa stringa di connessione.
// Il nome del driver tra parentesi graffe deve coincidere con quello di Get-OdbcDriver sul PC.
// Credenziali: utente di sola lettura retail_bi (scheda "Database" alla prima connessione).

// ---------------------------------------------------------------------------
// 1) Canale database: una query per vista. Il nome del primo passaggio è quello
//    che le righe successive usano: se lo cambi, cambialo anche sotto.
// ---------------------------------------------------------------------------

// Dimensioni e fatti delle fasi 1-3 (primo passaggio; i tipi seguono la guida 4, sezione 5)
retail_analytics_v_dim_date    = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_dim_date")
retail_analytics_v_dim_store   = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_dim_store")
retail_analytics_v_dim_product = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_dim_product")
retail_analytics_v_fact_sales  = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_sales")
retail_analytics_v_fact_target = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_target")

// Fase 5: viste omnicanale, query complete con i tipi

// v_dim_channel: due righe fisse (STORE, ONLINE)
let
    retail_analytics_v_dim_channel = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_dim_channel"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_dim_channel, {
        {"channel_code", type text}, {"channel_name", type text}})
in
    Tipi

// v_fact_transaction: uno scontrino o ordine completato per riga
let
    retail_analytics_v_fact_transaction = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_transaction"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_transaction, {
        {"transaction_key", Int64.Type}, {"date_key", Int64.Type}, {"store_key", Int64.Type},
        {"channel_code", type text}, {"hour_of_day", Int64.Type}, {"payment_method", type text},
        {"source", type text}, {"units", Int64.Type}, {"total_amount", Currency.Type}})
in
    Tipi

// v_fact_traffic: ingressi per negozio, giorno e ora
let
    retail_analytics_v_fact_traffic = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_traffic"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_traffic, {
        {"store_key", Int64.Type}, {"date_key", Int64.Type}, {"hour_of_day", Int64.Type}, {"visitors", Int64.Type}})
in
    Tipi

// v_fact_web_funnel: funnel online per giorno
let
    retail_analytics_v_fact_web_funnel = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_web_funnel"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_web_funnel, {
        {"date_key", Int64.Type}, {"sessions", Int64.Type}, {"product_views", Int64.Type},
        {"add_to_cart", Int64.Type}, {"checkouts", Int64.Type}, {"payments", Int64.Type}, {"orders", Int64.Type}})
in
    Tipi

// Fase 16: previsioni, giacenze, resi, assortimento e saldi

// v_fact_forecast: previsioni per negozio, giorno e misura (vendite e ingressi non si sommano)
let
    retail_analytics_v_fact_forecast = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_forecast"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_forecast, {
        {"date_key", Int64.Type}, {"store_key", Int64.Type}, {"measure", type text},
        {"forecast_value", Currency.Type}, {"forecast_source", type text}, {"reference_value", Currency.Type},
        {"model_value", Currency.Type}, {"model_variant", type text}, {"horizon_days", Int64.Type},
        {"origin_date", type date}, {"weather_source", type text}, {"actual_value", Currency.Type},
        {"deviation", Currency.Type}})
in
    Tipi

// v_fact_stock: giacenze del lunedi (simulate)
let
    retail_analytics_v_fact_stock = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_stock"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_stock, {
        {"date_key", Int64.Type}, {"store_key", Int64.Type}, {"product_key", Int64.Type},
        {"variant_key", Int64.Type}, {"size_label", type text}, {"color", type text},
        {"on_hand", Int64.Type}, {"stock_cost", Currency.Type}, {"stock_retail", Currency.Type}})
in
    Tipi

// v_fact_return: resi per data del reso (simulati)
let
    retail_analytics_v_fact_return = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_return"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_return, {
        {"date_key", Int64.Type}, {"store_key", Int64.Type}, {"product_key", Int64.Type},
        {"variant_key", Int64.Type}, {"size_label", type text}, {"channel_code", type text},
        {"reason", type text}, {"sale_date", type date}, {"quantity", Int64.Type},
        {"amount", Currency.Type}}),
    // Ordine delle taglie (S, M, L...) per "Ordina per colonna": va creata qui, non in DAX
    Ordine = Table.AddColumn(Tipi, "size_order", each
        Record.FieldOrDefault(
            [UNICA = 0, S = 101, M = 102, L = 103, XL = 104, XXL = 105, G2 = 202, G3 = 203],
            [size_label],
            try Number.FromText([size_label]) otherwise 999), Int64.Type)
in
    Ordine

// v_fact_assortment: proposte di riordino e di sconto, una fotografia al giorno
let
    retail_analytics_v_fact_assortment = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_assortment"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_assortment, {
        {"date_key", Int64.Type}, {"store_key", Int64.Type}, {"product_key", Int64.Type},
        {"variant_key", Int64.Type}, {"action", type text}, {"sku", type text},
        {"size_label", type text}, {"color", type text}, {"priority", type text},
        {"season", type text}, {"phase", type text}, {"on_hand", Int64.Type},
        {"sold_8_weeks", Int64.Type}, {"coverage_weeks", type number}, {"order_quantity", Int64.Type},
        {"discount_percent", Int64.Type}, {"list_price", Currency.Type}, {"discounted_price", Currency.Type},
        {"margin_after_discount_pct", type number}, {"tied_capital", Currency.Type}, {"apply_from", type date},
        {"sales_week", Int64.Type}, {"stock_date", type date}, {"reason", type text}})
in
    Tipi

// v_fact_season_balance: margine di stagione e residuo per l'outlet
let
    retail_analytics_v_fact_season_balance = Odbc.Query("driver={MySQL ODBC 26.10 Unicode Driver};server=127.0.0.1;port=3310;database=retail_analytics;sslmode=REQUIRED", "SELECT * FROM v_fact_season_balance"),
    Tipi = Table.TransformColumnTypes(retail_analytics_v_fact_season_balance, {
        {"date_key", Int64.Type}, {"store_key", Int64.Type}, {"season", type text},
        {"season_year", type text}, {"phase", type text}, {"revenue_to_date", Currency.Type},
        {"cost_to_date", Currency.Type}, {"on_hand", Int64.Type}, {"stock_cost", Currency.Type},
        {"expected_revenue", Currency.Type}, {"season_margin_pct", type number}, {"margin_headroom", Currency.Type},
        {"below_threshold", Int64.Type}, {"reduced_discounts", Int64.Type}, {"clearance_loss", Currency.Type},
        {"outlet_basis", type text}, {"outlet_pieces", Int64.Type}, {"outlet_cost", Currency.Type},
        {"outlet_revenue", Currency.Type}, {"outlet_profit", Currency.Type}, {"margin_with_outlet_pct", type number}})
in
    Tipi

// ---------------------------------------------------------------------------
// 2) Canale REST: KPI mensili già aggregati dall'applicazione.
//    RelativePath e Query tengono fisso l'indirizzo di base: è la forma che
//    Power BI Service accetta anche per l'aggiornamento pianificato.
//    Fase 7: le API dei KPI richiedono la chiave tecnica "powerbi". ApiKeyName indica
//    solo il NOME del parametro (api_key): il valore si inserisce nelle credenziali
//    "Chiave API Web" e resta fuori dalla query e dal file .pbix.
// ---------------------------------------------------------------------------
let
    Risposta = Json.Document(
        Web.Contents(
            "http://localhost:8081",
            [
                RelativePath = "api/v1/kpi/monthly",
                Query = [from = "2025-01-01", to = "2026-10-31"],
                ApiKeyName = "api_key"
            ]
        )
    ),
    Tabella = Table.FromRecords(Risposta),
    Tipi = Table.TransformColumnTypes(
        Tabella,
        {
            {"month", type text},
            {"revenue", Currency.Type},
            {"margin", Currency.Type},
            {"units", Int64.Type},
            {"target", Currency.Type}
        }
    )
in
    Tipi
