-- Dynamic Absan native app: secure order creation using the signed-in customer JWT.
-- Additive migration. Does not alter or delete existing tables or customer records.
-- Remove the first draft signature if this migration is replayed on an early test database.
drop function if exists public.create_mobile_order(text, text, text, text, text, text, jsonb);

create or replace function public.create_mobile_order(
  p_user_id uuid,
  p_customer_name text,
  p_phone text,
  p_address text,
  p_city text,
  p_postal_code text default null,
  p_notes text default null,
  p_items jsonb default '[]'::jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = pg_catalog, public, auth, pg_temp
as $function$
declare
  v_user_id uuid := p_user_id;
  v_user_email text;
  v_is_anonymous boolean;
  v_order_id uuid;
  v_order_code text;
  v_subtotal bigint := 0;
  v_item jsonb;
  v_product public.products%rowtype;
  v_qty integer;
  v_product_id uuid;
  v_phone text := regexp_replace(coalesce(p_phone, ''), '[^0-9+]', '', 'g');
begin
  if v_user_id is null then
    raise exception 'برای ثبت سفارش ابتدا وارد حساب شوید';
  end if;

  select email, is_anonymous into v_user_email, v_is_anonymous from auth.users where id = v_user_id;
  if v_is_anonymous then raise exception 'برای ثبت سفارش باید حساب دائمی داشته باشید'; end if;
  if v_user_email is null then
    raise exception 'حساب کاربری معتبر نیست';
  end if;

  if length(trim(coalesce(p_customer_name, ''))) < 2 or length(trim(coalesce(p_customer_name, ''))) > 120 then
    raise exception 'نام مشتری معتبر نیست';
  end if;
  if length(regexp_replace(v_phone, '[^0-9]', '', 'g')) < 8 or length(regexp_replace(v_phone, '[^0-9]', '', 'g')) > 15 then
    raise exception 'شماره تماس معتبر وارد کنید';
  end if;
  if length(trim(coalesce(p_address, ''))) < 8 or length(trim(coalesce(p_city, ''))) < 2 then
    raise exception 'نشانی کامل و شهر الزامی است';
  end if;
  if jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) < 1 or jsonb_array_length(p_items) > 40 then
    raise exception 'سبد خرید معتبر نیست';
  end if;
  if exists (
    select 1 from jsonb_array_elements(p_items) x
    group by x->>'product_id' having count(*) > 1
  ) then
    raise exception 'هر محصول باید فقط یک ردیف در سبد خرید داشته باشد';
  end if;
  if (select count(*) from public.orders where user_id = v_user_id and created_at > now() - interval '1 hour') >= 5 then
    raise exception 'تعداد سفارش‌های ثبت‌شده در این ساعت بیش از حد مجاز است';
  end if;

  v_order_code := upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 12));

  insert into public.orders (
    order_code, user_id, customer_name, phone, email, address, city,
    postal_code, notes, status, payment_method, payment_status,
    subtotal_toman, shipping_toman, discount_toman, total_toman, delivery_method
  ) values (
    v_order_code, v_user_id, trim(p_customer_name), trim(v_phone), v_user_email,
    trim(p_address), trim(p_city), nullif(trim(coalesce(p_postal_code, '')), ''),
    nullif(trim(coalesce(p_notes, '')), ''), 'new', 'manual_transfer', 'pending',
    0, 0, 0, 0, 'company_driver'
  ) returning id into v_order_id;

  for v_item in select value from jsonb_array_elements(p_items)
  loop
    if coalesce(v_item->>'product_id', '') !~* '^[0-9a-f-]{36}$' then
      raise exception 'شناسه محصول نامعتبر است';
    end if;
    v_product_id := (v_item->>'product_id')::uuid;
    v_qty := coalesce((v_item->>'quantity')::integer, 0);
    if v_qty < 1 or v_qty > 100 then raise exception 'تعداد محصول نامعتبر است'; end if;

    select * into v_product
    from public.products
    where id = v_product_id and is_published = true
    for update;

    if not found then raise exception 'یکی از محصولات دیگر در دسترس نیست'; end if;
    if v_product.price_toman is null or v_product.price_toman < 1 then
      raise exception 'قیمت یکی از محصولات هنوز ثبت نشده است';
    end if;
    if v_product.stock_quantity < v_qty then
      raise exception 'موجودی محصول % کافی نیست', v_product.name;
    end if;

    insert into public.order_items (
      order_id, product_id, product_name, sku, quantity, unit_price_toman, line_total_toman
    ) values (
      v_order_id, v_product.id, v_product.name, v_product.sku, v_qty,
      v_product.price_toman, v_product.price_toman * v_qty
    );

    update public.products set stock_quantity = stock_quantity - v_qty where id = v_product.id;
    insert into public.inventory_movements(product_id, movement_type, quantity, reason, reference, created_by)
    values (v_product.id, 'out', v_qty, 'ثبت سفارش اپلیکیشن', v_order_code, v_user_id);
    v_subtotal := v_subtotal + (v_product.price_toman * v_qty);
  end loop;

  update public.orders
  set subtotal_toman = v_subtotal, shipping_toman = 0, discount_toman = 0, total_toman = v_subtotal
  where id = v_order_id;

  insert into public.security_events(actor_id, event_type, entity_id, details)
  values (v_user_id, 'mobile.order.created', v_order_id::text,
    jsonb_build_object('order_code', v_order_code, 'payment_method', 'manual_transfer', 'shipping_toman', 0));

  return jsonb_build_object(
    'order_id', v_order_id,
    'order_code', v_order_code,
    'subtotal_toman', v_subtotal,
    'shipping_toman', 0,
    'total_toman', v_subtotal,
    'delivery_method', 'company_driver',
    'payment_method', 'manual_transfer'
  );
end;
$function$;

revoke all on function public.create_mobile_order(uuid, text, text, text, text, text, text, jsonb) from public;
revoke all on function public.create_mobile_order(uuid, text, text, text, text, text, text, jsonb) from anon;
revoke all on function public.create_mobile_order(uuid, text, text, text, text, text, text, jsonb) from authenticated;
grant execute on function public.create_mobile_order(uuid, text, text, text, text, text, text, jsonb) to service_role;
