-- Estado das execuções (ADR 7). run diz onde cada uma está; run_event guarda tudo o que aconteceu.
-- Datas em texto ISO 8601 (UTC). Hashes em hexadecimal. STRICT: o SQLite recusa valor de outro tipo.

create table run (
    id                     text primary key,
    task                   text not null,
    state                  text not null,
    spec_hash              text,
    plan_hash              text,
    spec_approval_hash     text,
    spec_approval_by       text,
    spec_approval_at       text,
    plan_approval_hash     text,
    plan_approval_by       text,
    plan_approval_at       text,
    artifact_hash          text,
    verified_hash          text,
    fixes                  integer not null,
    spent_tokens           integer not null,
    spent_time_nanos       integer not null
) strict;

-- O erro de cada verificação vermelha, na ordem em que apareceu.
create table run_error (
    run_id      text not null references run (id),
    position    integer not null,
    error_hash  text not null,
    primary key (run_id, position)
) strict;

create table run_event (
    run_id      text not null references run (id),
    position    integer not null,
    from_state  text,
    to_state    text not null,
    reason      text not null,
    at          text not null,
    primary key (run_id, position)
) strict;

-- O histórico só cresce: nem um erro no código consegue alterar ou apagar o que já aconteceu.
create trigger run_event_no_update before update on run_event
begin
    select raise(abort, 'run_event só aceita inclusão');
end;

create trigger run_event_no_delete before delete on run_event
begin
    select raise(abort, 'run_event só aceita inclusão');
end;
