-- O Planner pode perguntar de novo, uma vez, sobre o que as respostas abriram (ADR 16).
alter table spec_question add column round integer not null default 1;
