-- =========================================================
-- QC PLANT BOX MONITOR - SUPABASE DATABASE & SECURITY SETUP
-- Department of Public Order and Safety - Green Transport Division
-- =========================================================

-- 1. PROFILES TABLE (User Management & 5-User Cap)
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    email text not null,
    full_name text not null default '',
    role text not null default 'user' check (role in ('admin', 'user')),
    status text not null default 'pending' check (status in ('pending', 'approved', 'revoked')),
    last_sync_at timestamptz,
    created_at timestamptz not null default now()
);

-- 2. PLANT BOX PINS TABLE
create table if not exists public.plant_box_pins (
    id text primary key,
    latitude double precision not null,
    longitude double precision not null,
    street text not null default '',
    location_detail text not null default '',
    direction text not null default 'Westbound',
    barangay text not null default '',
    damage_level text not null default '',
    remarks text not null default '',
    status text not null default 'UNSETTLED' check (status in ('UNSETTLED', 'SETTLED')),
    map_thumbnail_path text,
    created_by_id uuid references auth.users(id),
    created_by_name text not null default '',
    updated_by_id uuid references auth.users(id),
    updated_by_name text not null default '',
    created_at bigint not null,
    updated_at bigint not null,
    is_deleted boolean not null default false
);

-- 3. PIN ATTACHMENTS TABLE (Original Full-Size Photos & Files)
create table if not exists public.pin_attachments (
    id text primary key,
    pin_id text not null references public.plant_box_pins(id) on delete cascade,
    file_name text not null,
    mime_type text not null,
    attachment_type text not null check (attachment_type in ('IMAGE', 'FILE')),
    photo_stage text not null default 'BEFORE' check (photo_stage in ('BEFORE', 'AFTER', 'GENERAL')),
    storage_path text not null,
    file_size_bytes bigint not null default 0,
    uploaded_by_name text not null default '',
    created_at bigint not null,
    is_deleted boolean not null default false
);

-- 4. AUDIT TRAIL / CONFLICT HISTORY TABLE
create table if not exists public.pin_audit_logs (
    id text primary key,
    pin_id text not null references public.plant_box_pins(id) on delete cascade,
    action_type text not null,
    actor_name text not null,
    summary text not null,
    previous_snapshot_json text,
    created_at bigint not null
);

-- 5. AUTO-CREATE PROFILE ON SIGNUP (First user becomes Super Admin!)
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    user_count integer;
begin
    select count(*) into user_count from public.profiles;
    insert into public.profiles (id, email, full_name, role, status)
    values (
        new.id,
        coalesce(new.email, ''),
        coalesce(new.raw_user_meta_data->>'full_name', split_part(coalesce(new.email, ''), '@', 1)),
        case when user_count = 0 then 'admin' else 'user' end,
        case when user_count = 0 then 'approved' else 'pending' end
    );
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute procedure public.handle_new_user();

-- 6. SECURITY HELPER FUNCTIONS
create or replace function public.is_approved_user()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
        where id = auth.uid() and status = 'approved'
    );
$$;

create or replace function public.is_admin_user()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
        where id = auth.uid() and role = 'admin' and status = 'approved'
    );
$$;

-- 7. ADMIN RPC: APPROVE USER WITH 5-USER LIMIT
create or replace function public.admin_set_user_status(target_user_id uuid, new_status text)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    approved_count integer;
begin
    if not public.is_admin_user() then
        raise exception 'Only the Admin can manage user access.';
    end if;

    if new_status not in ('approved', 'revoked', 'pending') then
        raise exception 'Invalid status.';
    end if;

    if target_user_id = auth.uid() and new_status <> 'approved' then
        raise exception 'Admin cannot revoke their own account.';
    end if;

    if new_status = 'approved' then
        select count(*) into approved_count
        from public.profiles
        where status = 'approved' and id <> target_user_id;

        if approved_count >= 5 then
            raise exception 'Maximum limit of 5 approved users reached. Revoke a user first.';
        end if;
    end if;

    update public.profiles
    set status = new_status
    where id = target_user_id;
end;
$$;

-- 8. ROW LEVEL SECURITY (RLS)
alter table public.profiles enable row level security;
alter table public.plant_box_pins enable row level security;
alter table public.pin_attachments enable row level security;
alter table public.pin_audit_logs enable row level security;

-- Profiles Policies
create policy "Users can view own profile or Admin can view all"
on public.profiles for select
using (auth.uid() = id or public.is_admin_user());

create policy "Approved users can update own last_sync_at"
on public.profiles for update
using (auth.uid() = id and public.is_approved_user())
with check (auth.uid() = id and public.is_approved_user());

-- Pins Policies (Only Approved Users)
create policy "Approved users can read pins"
on public.plant_box_pins for select
using (public.is_approved_user());

create policy "Approved users can insert pins"
on public.plant_box_pins for insert
with check (public.is_approved_user());

create policy "Approved users can update pins"
on public.plant_box_pins for update
using (public.is_approved_user())
with check (public.is_approved_user());

-- Attachments Policies
create policy "Approved users can read attachments"
on public.pin_attachments for select
using (public.is_approved_user());

create policy "Approved users can insert attachments"
on public.pin_attachments for insert
with check (public.is_approved_user());

create policy "Approved users can update attachments"
on public.pin_attachments for update
using (public.is_approved_user())
with check (public.is_approved_user());

create policy "Admin can delete attachments"
on public.pin_attachments for delete
using (public.is_admin_user());

-- Audit Logs Policies
create policy "Approved users can read audit logs"
on public.pin_audit_logs for select
using (public.is_approved_user());

create policy "Approved users can insert audit logs"
on public.pin_audit_logs for insert
with check (public.is_approved_user());

-- 9. PRIVATE STORAGE BUCKET FOR FULL-SIZE PHOTOS & FILES
insert into storage.buckets (id, name, public)
values ('plantbox-media', 'plantbox-media', false)
on conflict (id) do nothing;

create policy "Approved users can upload media"
on storage.objects for insert
with check (bucket_id = 'plantbox-media' and public.is_approved_user());

create policy "Approved users can view media"
on storage.objects for select
using (bucket_id = 'plantbox-media' and public.is_approved_user());

create policy "Approved users can update media"
on storage.objects for update
using (bucket_id = 'plantbox-media' and public.is_approved_user());

create policy "Admin can delete media"
on storage.objects for delete
using (bucket_id = 'plantbox-media' and public.is_admin_user());
