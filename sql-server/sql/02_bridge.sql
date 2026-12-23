-- Cầu nối Firestore -> SQL Server. Chạy sau TripMate.sql. Chạy lại nhiều lần được.
USE TripMateDB;
GO
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
GO

-- id chuỗi của Firestore -> id BIGINT của SQL. So sánh phân biệt hoa thường như Firestore.
IF OBJECT_ID(N'dbo.firebase_id_map', N'U') IS NULL
CREATE TABLE dbo.firebase_id_map (
    table_name  VARCHAR(40)   NOT NULL,
    firebase_id NVARCHAR(400) COLLATE Latin1_General_100_BIN2 NOT NULL,
    sql_id      BIGINT        NOT NULL,
    synced_at   DATETIME2(0)  NOT NULL CONSTRAINT DF_firebase_id_map_synced DEFAULT (SYSUTCDATETIME()),
    CONSTRAINT PK_firebase_id_map PRIMARY KEY CLUSTERED (table_name, firebase_id)
);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_firebase_id_map_sql' AND object_id = OBJECT_ID(N'dbo.firebase_id_map'))
    CREATE NONCLUSTERED INDEX IX_firebase_id_map_sql ON dbo.firebase_id_map (table_name, sql_id);
GO

IF OBJECT_ID(N'dbo.sync_error_log', N'U') IS NULL
CREATE TABLE dbo.sync_error_log (
    error_id    BIGINT IDENTITY(1,1) NOT NULL,
    source      NVARCHAR(100)  NOT NULL,
    firebase_id NVARCHAR(400)  NULL,
    message     NVARCHAR(2000) NOT NULL,
    created_at  DATETIME2(0)   NOT NULL CONSTRAINT DF_sync_error_log_created DEFAULT (SYSUTCDATETIME()),
    CONSTRAINT PK_sync_error_log PRIMARY KEY CLUSTERED (error_id)
);
GO
