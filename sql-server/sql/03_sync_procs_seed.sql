-- Stored procedure phục vụ đồng bộ và dữ liệu danh mục. Chạy sau 02.
USE TripMateDB;
GO
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
GO

CREATE OR ALTER PROCEDURE dbo.sp_LogSyncError
    @source      NVARCHAR(100),
    @firebase_id NVARCHAR(400) = NULL,
    @message     NVARCHAR(2000)
AS
BEGIN
    SET NOCOUNT ON;
    INSERT INTO dbo.sync_error_log (source, firebase_id, message) VALUES (@source, @firebase_id, @message);
END;
GO

-- Users ánh xạ theo email. Mật khẩu do Firebase Auth giữ nên hai cột mật khẩu chỉ là giá trị đánh dấu.
CREATE OR ALTER PROCEDURE dbo.sp_UpsertUserByEmail
    @email             NVARCHAR(255),
    @full_name         NVARCHAR(150),
    @phone_number      VARCHAR(20)   = NULL,
    @avatar_path       NVARCHAR(500) = NULL,
    @bank_code         VARCHAR(20)   = NULL,
    @bank_account_no   VARCHAR(50)   = NULL,
    @bank_account_name NVARCHAR(150) = NULL,
    @created_at        BIGINT,
    @updated_at        BIGINT,
    @user_id           BIGINT        = NULL   -- đã ánh xạ từ trước thì cập nhật đúng dòng đó
AS
BEGIN
    SET NOCOUNT ON;
    SET XACT_ABORT ON;
    BEGIN TRANSACTION;

    IF @user_id IS NULL OR NOT EXISTS (SELECT 1 FROM dbo.users WHERE user_id = @user_id)
        SELECT @user_id = user_id FROM dbo.users WITH (UPDLOCK, HOLDLOCK) WHERE email = @email;

    -- SĐT duy nhất: số đang thuộc người khác thì bỏ qua thay vì làm hỏng cả lần đồng bộ.
    IF @phone_number IS NOT NULL
       AND EXISTS (SELECT 1 FROM dbo.users WHERE phone_number = @phone_number AND (@user_id IS NULL OR user_id <> @user_id))
        SET @phone_number = NULL;

    IF @user_id IS NULL
    BEGIN
        INSERT INTO dbo.users (email, phone_number, password_hash, password_salt, full_name, avatar_path,
                               bank_code, bank_account_no, bank_account_name, created_at, updated_at)
        VALUES (@email, @phone_number, N'FIREBASE_AUTH', N'-', @full_name, @avatar_path,
                @bank_code, @bank_account_no, @bank_account_name, @created_at, @updated_at);
        SET @user_id = SCOPE_IDENTITY();
    END
    ELSE
        UPDATE dbo.users SET
            email = CASE WHEN EXISTS (SELECT 1 FROM dbo.users o WHERE o.email = @email AND o.user_id <> @user_id)
                         THEN email ELSE @email END,
            phone_number = @phone_number,
            full_name = @full_name,
            avatar_path = @avatar_path,
            bank_code = @bank_code,
            bank_account_no = @bank_account_no,
            bank_account_name = @bank_account_name,
            updated_at = @updated_at
        WHERE user_id = @user_id;

    COMMIT TRANSACTION;
    SELECT @user_id AS user_id;
END;
GO

-- Danh mục chi tiêu khớp enum ExpenseCategory của app.
INSERT INTO dbo.categories (name, icon_res_name, color_hex)
SELECT v.name, v.icon, v.color
FROM (VALUES
    (N'LODGING',   'ic_lodging',   '#0F7A63'),
    (N'FOOD',      'ic_food',      '#E07A1F'),
    (N'TRANSPORT', 'ic_transport', '#2F6FDB'),
    (N'TICKET',    'ic_ticket',    '#8E44AD'),
    (N'SHOPPING',  'ic_shopping',  '#D6336C'),
    (N'OTHER',     'ic_other',     '#6B7280')
) AS v(name, icon, color)
WHERE NOT EXISTS (SELECT 1 FROM dbo.categories c WHERE c.name = v.name);
GO
