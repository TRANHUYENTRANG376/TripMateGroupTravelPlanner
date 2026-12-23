

USE master;
GO

IF DB_ID(N'TripMateDB') IS NULL
BEGIN
    CREATE DATABASE TripMateDB;
END
GO

USE TripMateDB;
GO



-- 1. Bảng users
CREATE TABLE dbo.users (
    user_id           BIGINT IDENTITY(1,1) NOT NULL,
    email             NVARCHAR(255)        NOT NULL,
    phone_number      VARCHAR(20)          NULL,
    password_hash     NVARCHAR(512)        NOT NULL,
    password_salt     NVARCHAR(128)        NOT NULL,
    full_name         NVARCHAR(150)        NOT NULL,
    avatar_path       NVARCHAR(500)        NULL,
    bank_code         VARCHAR(20)          NULL,
    bank_account_no   VARCHAR(50)          NULL,
    bank_account_name NVARCHAR(150)        NULL,
    created_at        BIGINT               NOT NULL,
    updated_at        BIGINT               NOT NULL,
    CONSTRAINT PK_users PRIMARY KEY CLUSTERED (user_id),
    CONSTRAINT UQ_users_email UNIQUE (email)
);
GO

CREATE UNIQUE NONCLUSTERED INDEX UX_users_phone_number
    ON dbo.users (phone_number)
    WHERE phone_number IS NOT NULL;
GO

-- 2. Bảng trips
CREATE TABLE dbo.trips (
    trip_id               BIGINT IDENTITY(1,1) NOT NULL,
    trip_code             VARCHAR(20)          NOT NULL,
    title                 NVARCHAR(200)        NOT NULL,
    destination           NVARCHAR(255)        NOT NULL,
    lodging_name          NVARCHAR(255)        NULL,
    lodging_lat           FLOAT                NULL,
    lodging_lng           FLOAT                NULL,
    expected_member_count INT                  NOT NULL CONSTRAINT DF_trips_member_count DEFAULT (1),
    total_budget          BIGINT               NOT NULL CONSTRAINT DF_trips_total_budget DEFAULT (0),
    start_date            BIGINT               NOT NULL,
    end_date              BIGINT               NOT NULL,
    pace_level            VARCHAR(20)          NOT NULL CONSTRAINT DF_trips_pace_level DEFAULT ('BALANCED'),
    budget_tier           VARCHAR(20)          NOT NULL CONSTRAINT DF_trips_budget_tier DEFAULT ('MODERATE'),
    preferred_topics      NVARCHAR(500)        NOT NULL CONSTRAINT DF_trips_preferred_topics DEFAULT (N''),
    cover_image_path      NVARCHAR(500)        NULL,
    status                VARCHAR(20)          NOT NULL CONSTRAINT DF_trips_status DEFAULT ('PLANNING'),
    created_by_id         BIGINT               NOT NULL,
    created_at            BIGINT               NOT NULL,
    updated_at            BIGINT               NOT NULL,
    CONSTRAINT PK_trips PRIMARY KEY CLUSTERED (trip_id),
    CONSTRAINT UQ_trips_trip_code UNIQUE (trip_code),
    CONSTRAINT FK_trips_created_by FOREIGN KEY (created_by_id) REFERENCES dbo.users(user_id) ON DELETE NO ACTION,
    CONSTRAINT CK_trips_member_count CHECK (expected_member_count >= 1),
    CONSTRAINT CK_trips_total_budget CHECK (total_budget >= 0),
    CONSTRAINT CK_trips_dates CHECK (end_date >= start_date),
    CONSTRAINT CK_trips_pace_level CHECK (pace_level IN ('RELAXED', 'BALANCED', 'EXPLORE')),
    CONSTRAINT CK_trips_budget_tier CHECK (budget_tier IN ('ECONOMY', 'MODERATE', 'LUXURY')),
    CONSTRAINT CK_trips_status CHECK (status IN ('PLANNING', 'ONGOING', 'COMPLETED', 'CANCELLED'))
);
GO

CREATE NONCLUSTERED INDEX IX_trips_created_by_id ON dbo.trips (created_by_id);
GO

-- 3. Bảng trip_members
CREATE TABLE dbo.trip_members (
    trip_member_id BIGINT IDENTITY(1,1) NOT NULL,
    trip_id        BIGINT               NOT NULL,
    user_id        BIGINT               NOT NULL,
    nickname       NVARCHAR(150)        NOT NULL,
    role           VARCHAR(20)          NOT NULL CONSTRAINT DF_trip_members_role DEFAULT ('MEMBER'),
    sub_role       NVARCHAR(100)        NULL,
    join_status    VARCHAR(20)          NOT NULL CONSTRAINT DF_trip_members_join_status DEFAULT ('APPROVED'),
    is_active      BIT                  NOT NULL CONSTRAINT DF_trip_members_is_active DEFAULT (1),
    joined_at      BIGINT               NOT NULL,
    left_at        BIGINT               NULL,
    CONSTRAINT PK_trip_members PRIMARY KEY CLUSTERED (trip_member_id),
    CONSTRAINT UQ_trip_members_trip_user UNIQUE (trip_id, user_id),
    CONSTRAINT FK_trip_members_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_trip_members_user FOREIGN KEY (user_id) REFERENCES dbo.users(user_id) ON DELETE NO ACTION,
    CONSTRAINT CK_trip_members_role CHECK (role IN ('LEADER', 'MEMBER')),
    CONSTRAINT CK_trip_members_join_status CHECK (join_status IN ('PENDING', 'APPROVED', 'REJECTED'))
);
GO

CREATE NONCLUSTERED INDEX IX_trip_members_trip_id ON dbo.trip_members (trip_id);
CREATE NONCLUSTERED INDEX IX_trip_members_user_id ON dbo.trip_members (user_id);
CREATE NONCLUSTERED INDEX IX_trip_members_is_active ON dbo.trip_members (is_active);
GO


-- 4. Bảng places
CREATE TABLE dbo.places (
    place_id               BIGINT IDENTITY(1,1) NOT NULL,
    name                   NVARCHAR(255)        NOT NULL,
    address                NVARCHAR(500)        NOT NULL,
    category               VARCHAR(30)          NOT NULL,
    latitude               FLOAT                NOT NULL,
    longitude              FLOAT                NOT NULL,
    open_hours             NVARCHAR(100)        NOT NULL,
    suggested_duration_min INT                  NOT NULL CONSTRAINT DF_places_duration DEFAULT (120),
    ticket_price           BIGINT               NOT NULL CONSTRAINT DF_places_ticket_price DEFAULT (0),
    rating_avg             FLOAT                NOT NULL CONSTRAINT DF_places_rating_avg DEFAULT (0.0),
    review_count           INT                  NOT NULL CONSTRAINT DF_places_review_count DEFAULT (0),
    highlights_note        NVARCHAR(MAX)        NOT NULL CONSTRAINT DF_places_highlights DEFAULT (N''),
    CONSTRAINT PK_places PRIMARY KEY CLUSTERED (place_id),
    CONSTRAINT CK_places_category CHECK (category IN ('SIGHTSEEING', 'FOOD', 'BEACH', 'CAFE', 'HOTEL', 'NIGHT_MARKET')),
    CONSTRAINT CK_places_ticket_price CHECK (ticket_price >= 0)
);
GO

CREATE NONCLUSTERED INDEX IX_places_name ON dbo.places (name);
CREATE NONCLUSTERED INDEX IX_places_category ON dbo.places (category);
GO

-- 5. Bảng place_images
CREATE TABLE dbo.place_images (
    image_id          BIGINT IDENTITY(1,1) NOT NULL,
    place_id          BIGINT               NOT NULL,
    image_res_or_path NVARCHAR(500)        NOT NULL,
    sort_order        INT                  NOT NULL CONSTRAINT DF_place_images_sort_order DEFAULT (0),
    CONSTRAINT PK_place_images PRIMARY KEY CLUSTERED (image_id),
    CONSTRAINT FK_place_images_place FOREIGN KEY (place_id) REFERENCES dbo.places(place_id) ON DELETE CASCADE
);
GO

CREATE NONCLUSTERED INDEX IX_place_images_place_id ON dbo.place_images (place_id);
GO

-- 6. Bảng favorite_places
CREATE TABLE dbo.favorite_places (
    favorite_id BIGINT IDENTITY(1,1) NOT NULL,
    user_id     BIGINT               NOT NULL,
    place_id    BIGINT               NOT NULL,
    saved_at    BIGINT               NOT NULL,
    CONSTRAINT PK_favorite_places PRIMARY KEY CLUSTERED (favorite_id),
    CONSTRAINT UQ_favorite_places_user_place UNIQUE (user_id, place_id),
    CONSTRAINT FK_favorite_places_user FOREIGN KEY (user_id) REFERENCES dbo.users(user_id) ON DELETE CASCADE,
    CONSTRAINT FK_favorite_places_place FOREIGN KEY (place_id) REFERENCES dbo.places(place_id) ON DELETE CASCADE
);
GO

CREATE NONCLUSTERED INDEX IX_favorite_places_user_id ON dbo.favorite_places (user_id);
CREATE NONCLUSTERED INDEX IX_favorite_places_place_id ON dbo.favorite_places (place_id);
GO

CREATE TABLE dbo.place_reviews (
    review_id      BIGINT IDENTITY(1,1) NOT NULL,
    place_id       BIGINT               NOT NULL,
    user_id        BIGINT               NOT NULL,
    rating         INT                  NOT NULL,
    highlight_tags NVARCHAR(500)        NOT NULL CONSTRAINT DF_place_reviews_tags DEFAULT (N''),
    comment        NVARCHAR(MAX)        NOT NULL,
    created_at     BIGINT               NOT NULL,
    CONSTRAINT PK_place_reviews PRIMARY KEY CLUSTERED (review_id),
    CONSTRAINT FK_place_reviews_place FOREIGN KEY (place_id) REFERENCES dbo.places(place_id) ON DELETE CASCADE,
    CONSTRAINT FK_place_reviews_user FOREIGN KEY (user_id) REFERENCES dbo.users(user_id) ON DELETE CASCADE,
    CONSTRAINT CK_place_reviews_rating CHECK (rating BETWEEN 1 AND 5)
);
GO

CREATE NONCLUSTERED INDEX IX_place_reviews_place_id ON dbo.place_reviews (place_id);
CREATE NONCLUSTERED INDEX IX_place_reviews_user_id ON dbo.place_reviews (user_id);
GO

CREATE TABLE dbo.trip_activities (
    activity_id           BIGINT IDENTITY(1,1) NOT NULL,
    trip_id               BIGINT               NOT NULL,
    place_id              BIGINT               NULL,
    day_index             INT                  NOT NULL CONSTRAINT DF_trip_activities_day DEFAULT (1),
    order_index           INT                  NOT NULL CONSTRAINT DF_trip_activities_order DEFAULT (1),
    title                 NVARCHAR(255)        NOT NULL,
    category              NVARCHAR(100)        NOT NULL,
    location              NVARCHAR(500)        NOT NULL,
    start_time_min        INT                  NOT NULL,
    end_time_min          INT                  NOT NULL,
    transport_mode        NVARCHAR(100)        NULL,
    travel_from_prev_min  INT                  NOT NULL CONSTRAINT DF_trip_activities_travel_min DEFAULT (0),
    distance_from_prev_km FLOAT                NOT NULL CONSTRAINT DF_trip_activities_distance_km DEFAULT (0.0),
    cost_estimate         BIGINT               NOT NULL CONSTRAINT DF_trip_activities_cost DEFAULT (0),
    note                  NVARCHAR(MAX)        NULL,
    status                VARCHAR(20)          NOT NULL CONSTRAINT DF_trip_activities_status DEFAULT ('PENDING'),
    updated_at            BIGINT               NOT NULL,
    CONSTRAINT PK_trip_activities PRIMARY KEY CLUSTERED (activity_id),
    CONSTRAINT FK_trip_activities_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_trip_activities_place FOREIGN KEY (place_id) REFERENCES dbo.places(place_id) ON DELETE SET NULL,
    CONSTRAINT CK_trip_activities_day CHECK (day_index >= 1),
    CONSTRAINT CK_trip_activities_start CHECK (start_time_min BETWEEN 0 AND 1439),
    CONSTRAINT CK_trip_activities_end CHECK (end_time_min >= start_time_min),
    CONSTRAINT CK_trip_activities_travel CHECK (travel_from_prev_min >= 0),
    CONSTRAINT CK_trip_activities_distance CHECK (distance_from_prev_km >= 0.0),
    CONSTRAINT CK_trip_activities_cost CHECK (cost_estimate >= 0),
    CONSTRAINT CK_trip_activities_status CHECK (status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED'))
);
GO

CREATE NONCLUSTERED INDEX IX_trip_activities_trip_day_order ON dbo.trip_activities (trip_id, day_index, order_index);
CREATE NONCLUSTERED INDEX IX_trip_activities_place_id ON dbo.trip_activities (place_id);
GO


-- 9. Bảng prep_configs
CREATE TABLE dbo.prep_configs (
    prep_config_id     BIGINT IDENTITY(1,1) NOT NULL,
    trip_id            BIGINT               NOT NULL,
    user_id            BIGINT               NOT NULL,
    speed_mode         VARCHAR(20)          NOT NULL CONSTRAINT DF_prep_configs_speed DEFAULT ('NORMAL'),
    hygiene_min        INT                  NOT NULL CONSTRAINT DF_prep_configs_hygiene DEFAULT (25),
    outfit_min         INT                  NOT NULL CONSTRAINT DF_prep_configs_outfit DEFAULT (20),
    breakfast_min      INT                  NOT NULL CONSTRAINT DF_prep_configs_breakfast DEFAULT (30),
    buffer_min         INT                  NOT NULL CONSTRAINT DF_prep_configs_buffer DEFAULT (15),
    auto_alarm_enabled BIT                  NOT NULL CONSTRAINT DF_prep_configs_auto_alarm DEFAULT (1),
    updated_at         BIGINT               NOT NULL,
    CONSTRAINT PK_prep_configs PRIMARY KEY CLUSTERED (prep_config_id),
    CONSTRAINT UQ_prep_configs_trip_user UNIQUE (trip_id, user_id),
    CONSTRAINT FK_prep_configs_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_prep_configs_user FOREIGN KEY (user_id) REFERENCES dbo.users(user_id) ON DELETE CASCADE,
    CONSTRAINT CK_prep_configs_speed CHECK (speed_mode IN ('FAST', 'NORMAL', 'SLOW')),
    CONSTRAINT CK_prep_configs_hygiene CHECK (hygiene_min >= 0),
    CONSTRAINT CK_prep_configs_outfit CHECK (outfit_min >= 0),
    CONSTRAINT CK_prep_configs_breakfast CHECK (breakfast_min >= 0),
    CONSTRAINT CK_prep_configs_buffer CHECK (buffer_min >= 0)
);
GO

CREATE NONCLUSTERED INDEX IX_prep_configs_trip_id ON dbo.prep_configs (trip_id);
CREATE NONCLUSTERED INDEX IX_prep_configs_user_id ON dbo.prep_configs (user_id);
GO

-- 10. Bảng trip_alarms
CREATE TABLE dbo.trip_alarms (
    alarm_id             BIGINT IDENTITY(1,1) NOT NULL,
    trip_id              BIGINT               NOT NULL,
    user_id              BIGINT               NOT NULL,
    day_index            INT                  NOT NULL,
    alarm_date           BIGINT               NOT NULL,
    wake_up_time_min     INT                  NOT NULL,
    depart_time_min      INT                  NOT NULL,
    first_activity_title NVARCHAR(255)        NOT NULL,
    is_manual            BIT                  NOT NULL CONSTRAINT DF_trip_alarms_is_manual DEFAULT (0),
    is_enabled           BIT                  NOT NULL CONSTRAINT DF_trip_alarms_is_enabled DEFAULT (1),
    CONSTRAINT PK_trip_alarms PRIMARY KEY CLUSTERED (alarm_id),
    CONSTRAINT UQ_trip_alarms_trip_user_day UNIQUE (trip_id, user_id, day_index),
    CONSTRAINT FK_trip_alarms_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_trip_alarms_user FOREIGN KEY (user_id) REFERENCES dbo.users(user_id) ON DELETE CASCADE,
    CONSTRAINT CK_trip_alarms_day CHECK (day_index >= 1),
    CONSTRAINT CK_trip_alarms_wake CHECK (wake_up_time_min BETWEEN 0 AND 1439),
    CONSTRAINT CK_trip_alarms_depart CHECK (depart_time_min BETWEEN 0 AND 1439)
);
GO

CREATE NONCLUSTERED INDEX IX_trip_alarms_trip_id ON dbo.trip_alarms (trip_id);
CREATE NONCLUSTERED INDEX IX_trip_alarms_user_id ON dbo.trip_alarms (user_id);
GO

-- 11. Bảng categories
CREATE TABLE dbo.categories (
    category_id   BIGINT IDENTITY(1,1) NOT NULL,
    name          NVARCHAR(100)        NOT NULL,
    icon_res_name VARCHAR(100)         NOT NULL,
    color_hex     VARCHAR(10)          NOT NULL CONSTRAINT DF_categories_color DEFAULT ('#0F7A63'),
    is_default    BIT                  NOT NULL CONSTRAINT DF_categories_is_default DEFAULT (1),
    CONSTRAINT PK_categories PRIMARY KEY CLUSTERED (category_id),
    CONSTRAINT UQ_categories_name UNIQUE (name)
);
GO

-- 12. Bảng expenses
CREATE TABLE dbo.expenses (
    expense_id         BIGINT IDENTITY(1,1) NOT NULL,
    trip_id            BIGINT               NOT NULL,
    payer_member_id    BIGINT               NOT NULL,
    category_id        BIGINT               NOT NULL,
    title              NVARCHAR(255)        NOT NULL,
    amount             BIGINT               NOT NULL,
    receipt_image_path NVARCHAR(500)        NULL,
    expense_date       BIGINT               NOT NULL,
    split_type         VARCHAR(20)          NOT NULL CONSTRAINT DF_expenses_split_type DEFAULT ('EQUAL'),
    created_at         BIGINT               NOT NULL,
    updated_at         BIGINT               NOT NULL,
    CONSTRAINT PK_expenses PRIMARY KEY CLUSTERED (expense_id),
    CONSTRAINT FK_expenses_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_expenses_payer FOREIGN KEY (payer_member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION,
    CONSTRAINT FK_expenses_category FOREIGN KEY (category_id) REFERENCES dbo.categories(category_id) ON DELETE NO ACTION,
    CONSTRAINT CK_expenses_amount CHECK (amount > 0),
    CONSTRAINT CK_expenses_split_type CHECK (split_type IN ('EQUAL'))
);
GO

CREATE NONCLUSTERED INDEX IX_expenses_trip_id ON dbo.expenses (trip_id);
CREATE NONCLUSTERED INDEX IX_expenses_payer_member_id ON dbo.expenses (payer_member_id);
CREATE NONCLUSTERED INDEX IX_expenses_category_id ON dbo.expenses (category_id);
GO

-- 13. Bảng expense_splits (KHÔNG có is_settled, settled_at theo đúng đặc tả V6)
CREATE TABLE dbo.expense_splits (
    split_id     BIGINT IDENTITY(1,1) NOT NULL,
    expense_id   BIGINT               NOT NULL,
    member_id    BIGINT               NOT NULL,
    split_amount BIGINT               NOT NULL,
    CONSTRAINT PK_expense_splits PRIMARY KEY CLUSTERED (split_id),
    CONSTRAINT UQ_expense_splits_expense_member UNIQUE (expense_id, member_id),
    CONSTRAINT FK_expense_splits_expense FOREIGN KEY (expense_id) REFERENCES dbo.expenses(expense_id) ON DELETE CASCADE,
    CONSTRAINT FK_expense_splits_member FOREIGN KEY (member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION,
    CONSTRAINT CK_expense_splits_amount CHECK (split_amount >= 0)
);
GO

CREATE NONCLUSTERED INDEX IX_expense_splits_expense_id ON dbo.expense_splits (expense_id);
CREATE NONCLUSTERED INDEX IX_expense_splits_member_id ON dbo.expense_splits (member_id);
GO


CREATE TABLE dbo.settlement_transactions (
    settlement_id  BIGINT IDENTITY(1,1) NOT NULL,
    trip_id        BIGINT               NOT NULL,
    from_member_id BIGINT               NOT NULL,
    to_member_id   BIGINT               NOT NULL,
    amount         BIGINT               NOT NULL,
    payment_method VARCHAR(20)          NOT NULL CONSTRAINT DF_settlements_method DEFAULT ('VIETQR'),
    qr_payload     NVARCHAR(1000)       NULL,
    status         VARCHAR(20)          NOT NULL CONSTRAINT DF_settlements_status DEFAULT ('PENDING'),
    settled_at     BIGINT               NULL,
    CONSTRAINT PK_settlement_transactions PRIMARY KEY CLUSTERED (settlement_id),
    CONSTRAINT FK_settlements_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_settlements_from_member FOREIGN KEY (from_member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION,
    CONSTRAINT FK_settlements_to_member FOREIGN KEY (to_member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION,
    CONSTRAINT CK_settlements_amount CHECK (amount > 0),
    CONSTRAINT CK_settlements_method CHECK (payment_method IN ('VIETQR', 'BANK_TRANSFER', 'CASH')),
    CONSTRAINT CK_settlements_status CHECK (status IN ('PENDING', 'COMPLETED'))
);
GO

CREATE NONCLUSTERED INDEX IX_settlements_trip_id ON dbo.settlement_transactions (trip_id);
CREATE NONCLUSTERED INDEX IX_settlements_from_member_id ON dbo.settlement_transactions (from_member_id);
CREATE NONCLUSTERED INDEX IX_settlements_to_member_id ON dbo.settlement_transactions (to_member_id);
GO



-- 15. Bảng polls
CREATE TABLE dbo.polls (
    poll_id              BIGINT IDENTITY(1,1) NOT NULL,
    trip_id              BIGINT               NOT NULL,
    created_by_member_id BIGINT               NOT NULL,
    question             NVARCHAR(500)        NOT NULL,
    deadline_at          BIGINT               NOT NULL,
    status               VARCHAR(20)          NOT NULL CONSTRAINT DF_polls_status DEFAULT ('OPEN'),
    created_at           BIGINT               NOT NULL,
    CONSTRAINT PK_polls PRIMARY KEY CLUSTERED (poll_id),
    CONSTRAINT FK_polls_trip FOREIGN KEY (trip_id) REFERENCES dbo.trips(trip_id) ON DELETE CASCADE,
    CONSTRAINT FK_polls_created_by FOREIGN KEY (created_by_member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION,
    CONSTRAINT CK_polls_status CHECK (status IN ('OPEN', 'CLOSED'))
);
GO

CREATE NONCLUSTERED INDEX IX_polls_trip_id ON dbo.polls (trip_id);
GO

-- 16. Bảng poll_options
CREATE TABLE dbo.poll_options (
    option_id          BIGINT IDENTITY(1,1) NOT NULL,
    poll_id            BIGINT               NOT NULL,
    added_by_member_id BIGINT               NOT NULL,
    title              NVARCHAR(255)        NOT NULL,
    subtitle           NVARCHAR(255)        NULL,
    CONSTRAINT PK_poll_options PRIMARY KEY CLUSTERED (option_id),
    CONSTRAINT FK_poll_options_poll FOREIGN KEY (poll_id) REFERENCES dbo.polls(poll_id) ON DELETE CASCADE,
    CONSTRAINT FK_poll_options_added_by FOREIGN KEY (added_by_member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION
);
GO

CREATE NONCLUSTERED INDEX IX_poll_options_poll_id ON dbo.poll_options (poll_id);
GO

-- 17. Bảng poll_votes
CREATE TABLE dbo.poll_votes (
    vote_id   BIGINT IDENTITY(1,1) NOT NULL,
    poll_id   BIGINT               NOT NULL,
    option_id BIGINT               NOT NULL,
    member_id BIGINT               NOT NULL,
    voted_at  BIGINT               NOT NULL,
    CONSTRAINT PK_poll_votes PRIMARY KEY CLUSTERED (vote_id),
    CONSTRAINT UQ_poll_votes_poll_member UNIQUE (poll_id, member_id),
   
    CONSTRAINT FK_poll_votes_poll FOREIGN KEY (poll_id) REFERENCES dbo.polls(poll_id) ON DELETE NO ACTION,
    CONSTRAINT FK_poll_votes_option FOREIGN KEY (option_id) REFERENCES dbo.poll_options(option_id) ON DELETE CASCADE,
    CONSTRAINT FK_poll_votes_member FOREIGN KEY (member_id) REFERENCES dbo.trip_members(trip_member_id) ON DELETE NO ACTION
);
GO

CREATE NONCLUSTERED INDEX IX_poll_votes_poll_id ON dbo.poll_votes (poll_id);
CREATE NONCLUSTERED INDEX IX_poll_votes_option_id ON dbo.poll_votes (option_id);
GO

CREATE OR ALTER PROCEDURE dbo.sp_DeleteTripHard
    @TripId BIGINT
AS
BEGIN
    SET NOCOUNT ON;
    SET XACT_ABORT ON;

    IF NOT EXISTS (SELECT 1 FROM dbo.trips WHERE trip_id = @TripId)
    BEGIN
        THROW 50001, N'Không tìm thấy chuyến đi cần xóa.', 1;
    END

    BEGIN TRY
        BEGIN TRANSACTION;

        -- 1. Nhóm Bình chọn
        DELETE pv
        FROM dbo.poll_votes pv
        INNER JOIN dbo.polls p ON pv.poll_id = p.poll_id
        WHERE p.trip_id = @TripId;

        DELETE po
        FROM dbo.poll_options po
        INNER JOIN dbo.polls p ON po.poll_id = p.poll_id
        WHERE p.trip_id = @TripId;

        DELETE FROM dbo.polls WHERE trip_id = @TripId;

        -- 2. Nhóm Chi tiêu & Quyết toán
        DELETE FROM dbo.settlement_transactions WHERE trip_id = @TripId;

        DELETE es
        FROM dbo.expense_splits es
        INNER JOIN dbo.expenses e ON es.expense_id = e.expense_id
        WHERE e.trip_id = @TripId;

        DELETE FROM dbo.expenses WHERE trip_id = @TripId;

        -- 3. Nhóm Báo thức, Chuẩn bị & Lịch trình
        DELETE FROM dbo.trip_alarms WHERE trip_id = @TripId;
        DELETE FROM dbo.prep_configs WHERE trip_id = @TripId;
        DELETE FROM dbo.trip_activities WHERE trip_id = @TripId;

        -- 4. Thành viên & Chuyến đi gốc
        DELETE FROM dbo.trip_members WHERE trip_id = @TripId;
        DELETE FROM dbo.trips WHERE trip_id = @TripId;

        COMMIT TRANSACTION;
    END TRY
    BEGIN CATCH
        IF @@TRANCOUNT > 0
            ROLLBACK TRANSACTION;
        THROW;
    END CATCH
END;
GO