-- O que uma spec precisa para continuar depois de uma parada (ADR 15): de onde o projeto é copiado, as
-- perguntas, o que a pessoa já respondeu e por que ela recusou.

create table spec_request (
    run_id               text primary key,
    repository           text not null,
    revision             text not null,
    directory            text,
    model                text not null,
    stage_timeout_nanos  integer not null,
    max_tokens           integer not null
) strict;

-- answer: nulo enquanto a pessoa não respondeu; vazio quando ela respondeu que não sabe.
create table spec_question (
    run_id      text not null references spec_request (run_id),
    position    integer not null,
    text        text not null,
    suggestion  text not null,
    answer      text,
    primary key (run_id, position)
) strict;

create table spec_correction (
    run_id      text not null references spec_request (run_id),
    position    integer not null,
    comment     text not null,
    primary key (run_id, position)
) strict;
