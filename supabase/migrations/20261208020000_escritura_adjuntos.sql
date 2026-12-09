begin;

create table public.cmq_adjuntos (
    documento_id uuid primary key references public.cmq_documentos(id) on delete cascade,
    contenido bytea not null check (octet_length(contenido) between 1 and 10485760)
);
alter table public.cmq_adjuntos enable row level security;
revoke all on public.cmq_adjuntos from public, anon, authenticated;
grant select on public.cmq_adjuntos to authenticated;
create policy cmq_adjunto_visible on public.cmq_adjuntos for select to authenticated
    using (exists (select 1 from public.cmq_documentos d where d.id = documento_id));

create function public.cmq_leer_adjunto(p_id bigint) returns text
language sql stable security invoker set search_path = '' as $$
    select encode(a.contenido, 'base64') from public.cmq_adjuntos a
    join public.cmq_documentos d on d.id = a.documento_id where d.app_id = p_id
$$;

create function public.cmq_mutar_documento(
    p_operacion text, p_id bigint default null, p_titulo text default null,
    p_tipo text default null, p_observacion text default '', p_decision text default null,
    p_nombre text default null, p_mime text default null, p_archivo text default null,
    p_clave uuid default null
) returns bigint
language plpgsql security definer set search_path = '' as $$
declare
    perfil public.cmq_perfiles%rowtype;
    documento public.cmq_documentos%rowtype;
    resultado bigint;
    fecha timestamptz := now();
    contenido bytea;
    observacion_entrada text := btrim(coalesce(p_observacion, ''));
    evento text;
begin
    select * into perfil from public.cmq_perfiles where usuario_id = auth.uid();
    if perfil.usuario_id is null or p_operacion is null
        or p_operacion not in ('crear', 'editar', 'eliminar', 'revisar') then
        raise exception 'Operación no disponible' using errcode = '42501';
    end if;
    if char_length(observacion_entrada) > 500 then raise exception 'Observación demasiado larga'; end if;

    if p_operacion <> 'crear' then
        select * into documento from public.cmq_documentos where app_id = p_id for update;
        if documento.id is null or not ((
            perfil.rol = 'FUNCIONARIO' and p_operacion in ('editar', 'eliminar')
            and documento.titular_id = perfil.usuario_id
        ) or (
            perfil.rol = 'REVISOR' and p_operacion = 'revisar'
            and documento.centro_id = perfil.centro_id and documento.titular_id <> perfil.usuario_id
        )) then raise exception 'Operación no autorizada' using errcode = '42501'; end if;
        if documento.estado <> 'PENDIENTE' then raise exception 'El documento ya fue revisado'; end if;
    elsif perfil.rol <> 'FUNCIONARIO' then
        raise exception 'Solo el funcionario puede registrar' using errcode = '42501';
    end if;

    if p_operacion = 'eliminar' then
        delete from public.cmq_documentos where id = documento.id;
        return p_id;
    end if;

    if p_operacion in ('crear', 'editar') and (
        p_titulo is null or char_length(btrim(p_titulo)) not between 3 and 80
        or p_tipo is null or p_tipo not in ('CERTIFICADO', 'CONTRATO', 'ANTECEDENTE')
    ) then raise exception 'Título o tipo inválido'; end if;

    if p_operacion = 'crear' then
        if p_nombre is null or char_length(p_nombre) not between 1 and 200 or p_mime is null
            or p_mime not in ('application/pdf','image/jpeg','image/png')
            or p_archivo is null or char_length(p_archivo) > 13981016 then
            raise exception 'Adjunto inválido';
        end if;
        contenido := decode(p_archivo, 'base64');
        if octet_length(contenido) not between 1 and 10485760 or not (
            (p_mime = 'application/pdf' and left(encode(contenido, 'escape'), 5) = '%PDF-')
            or (p_mime = 'image/jpeg' and substring(contenido from 1 for 2) = decode('ffd8', 'hex'))
            or (p_mime = 'image/png' and substring(contenido from 1 for 8) = decode('89504e470d0a1a0a', 'hex'))
        ) then raise exception 'Adjunto inválido'; end if;
        insert into public.cmq_documentos (
            id, titular_id, centro_id, titular_app_id, titular_nombre, titulo, tipo, observacion,
            historial, adjunto_nombre, adjunto_mime, adjunto_bytes
        ) values (
            coalesce(p_clave, gen_random_uuid()), perfil.usuario_id, perfil.centro_id, perfil.app_id, perfil.nombre,
            btrim(p_titulo), p_tipo, observacion_entrada,
            jsonb_build_array(jsonb_build_object('titulo','Documento cargado','actor',perfil.nombre,'fecha',fecha)),
            p_nombre, p_mime, octet_length(contenido)
        ) on conflict (id) do nothing returning app_id, id into resultado, documento.id;
        if resultado is null then
            select app_id into resultado from public.cmq_documentos where id = p_clave and titular_id = perfil.usuario_id;
            if resultado is null then raise exception 'Identificador no disponible' using errcode = '42501'; end if;
            return resultado;
        end if;
        insert into public.cmq_adjuntos values (documento.id, contenido);
        return resultado;
    end if;

    if p_operacion = 'editar' then
        if (documento.titulo, documento.tipo, documento.observacion) = (btrim(p_titulo), p_tipo, observacion_entrada) then return p_id; end if;
        update public.cmq_documentos set titulo = btrim(p_titulo), tipo = p_tipo, observacion = observacion_entrada
            where id = documento.id;
        evento := 'Datos del documento modificados';
    else
        if p_decision is null or p_decision not in ('APROBADO', 'RECHAZADO')
            or (p_decision = 'RECHAZADO' and observacion_entrada = '') then raise exception 'Decisión u observación inválida'; end if;
        update public.cmq_documentos set estado = p_decision, revisor_nombre = perfil.nombre,
            revision_observacion = observacion_entrada, revision_fecha = fecha where id = documento.id;
        evento := case when p_decision = 'APROBADO' then 'Documento aprobado' else 'Documento rechazado' end;
    end if;
    update public.cmq_documentos set historial = historial ||
        jsonb_build_array(jsonb_build_object('titulo',evento,'actor',perfil.nombre,'fecha',fecha))
        where id = documento.id;
    return p_id;
end
$$;

revoke all on function public.cmq_leer_adjunto(bigint) from public, anon, authenticated;
grant execute on function public.cmq_leer_adjunto(bigint) to authenticated;
revoke all on function public.cmq_mutar_documento(text,bigint,text,text,text,text,text,text,text,uuid) from public, anon, authenticated;
grant execute on function public.cmq_mutar_documento(text,bigint,text,text,text,text,text,text,text,uuid) to authenticated;
commit;
