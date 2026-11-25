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
