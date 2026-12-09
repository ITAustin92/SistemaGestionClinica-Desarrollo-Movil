begin;

create table public.cmq_centros (
    id uuid primary key default gen_random_uuid(),
    nombre text not null unique
);

create table public.cmq_perfiles (
    usuario_id uuid primary key references auth.users(id),
    centro_id uuid not null references public.cmq_centros(id),
    nombre text not null,
    rol text not null check (rol in ('FUNCIONARIO', 'REVISOR')),
    unique (usuario_id, centro_id)
);

create table public.cmq_documentos (
    id uuid primary key default gen_random_uuid(),
    titular_id uuid not null,
    centro_id uuid not null,
    titulo text not null check (char_length(btrim(titulo)) between 3 and 80),
    tipo text not null check (tipo in ('CERTIFICADO', 'CONTRATO', 'ANTECEDENTE')),
    observacion text not null default '' check (char_length(observacion) <= 500),
    estado text not null default 'PENDIENTE' check (estado in ('PENDIENTE', 'APROBADO', 'RECHAZADO')),
    fecha_carga timestamptz not null default now(),
    foreign key (titular_id, centro_id) references public.cmq_perfiles(usuario_id, centro_id)
);

create index cmq_documentos_titular_idx on public.cmq_documentos(titular_id, fecha_carga desc);
create index cmq_documentos_centro_idx on public.cmq_documentos(centro_id, fecha_carga desc);

alter table public.cmq_centros enable row level security;
alter table public.cmq_perfiles enable row level security;
alter table public.cmq_documentos enable row level security;

revoke all on public.cmq_centros, public.cmq_perfiles, public.cmq_documentos from public, anon, authenticated;
grant select on public.cmq_centros, public.cmq_perfiles, public.cmq_documentos to authenticated;

create policy cmq_perfil_propio on public.cmq_perfiles
    for select to authenticated
    using (usuario_id = (select auth.uid()));

create policy cmq_centro_propio on public.cmq_centros
    for select to authenticated
    using (exists (
        select 1 from public.cmq_perfiles as perfil
        where perfil.usuario_id = (select auth.uid())
          and perfil.centro_id = cmq_centros.id
    ));

create policy cmq_documentos_visibles on public.cmq_documentos
    for select to authenticated
    using (exists (
        select 1 from public.cmq_perfiles as perfil
        where perfil.usuario_id = (select auth.uid())
          and (
              (perfil.rol = 'FUNCIONARIO' and perfil.usuario_id = cmq_documentos.titular_id)
              or (perfil.rol = 'REVISOR' and perfil.centro_id = cmq_documentos.centro_id
                  and perfil.usuario_id <> cmq_documentos.titular_id)
          )
    ));

commit;
