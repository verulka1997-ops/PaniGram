const enc = new TextEncoder();
const json = (data,status=200)=>new Response(JSON.stringify(data),{status,headers:{"content-type":"application/json; charset=utf-8","cache-control":"no-store"}});
const rid=()=>{const b=crypto.getRandomValues(new Uint8Array(16));let s="";for(const x of b)s+=String.fromCharCode(x);return btoa(s).replace(/=/g,"").replace(/\+/g,"-").replace(/\//g,"_");};
async function auth(req,db){
 const m=(req.headers.get("authorization")||"").match(/^Bearer\s+([A-Za-z0-9_-]{30,})$/);if(!m)return null;
 const h=await crypto.subtle.digest("SHA-256",enc.encode(m[1]));
 const hash=btoa(String.fromCharCode(...new Uint8Array(h))).replace(/=/g,"").replace(/\+/g,"-").replace(/\//g,"_");
 return db.prepare("SELECT u.id,u.public_id,u.username,u.display_name,u.avatar_url FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token_hash=? AND s.expires_at>?").bind(hash,Math.floor(Date.now()/1000)).first();
}
async function body(req){try{return await req.json()}catch{return null}}
async function ensureGlobalChat(db, me){
 const now=Math.floor(Date.now()/1000);
 await db.prepare("INSERT OR IGNORE INTO conversations(public_id,type,title,created_by,created_at,updated_at) VALUES('panigram-global-chat','group','Общий чат PaniGram',?,?,?)").bind(me.id,now,now).run();
 const chat=await db.prepare("SELECT id FROM conversations WHERE public_id='panigram-global-chat'").first();
 if(chat) await db.prepare("INSERT OR IGNORE INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'member',?)").bind(chat.id,me.id,now).run();
}
export async function handleMessaging(req,env){
 const p=new URL(req.url).pathname;
 if(!p.startsWith("/v1/chats")&&!p.startsWith("/v1/profile"))return null;
 const me=await auth(req,env.DB);if(!me)return json({error:"unauthorized",message:"Нужно войти."},401);
 if(req.method==="GET"&&p==="/v1/profile/me"){
  const profile=await env.DB.prepare("SELECT bio,avatar_url AS avatarUrl FROM user_profiles WHERE user_id=?").bind(me.id).first();
  return json({user:me,profile:profile||{bio:"",avatarUrl:me.avatar_url}});
 }
 if((req.method==="PATCH"||req.method==="POST")&&p==="/v1/profile/username"){
  const b=await body(req),username=typeof b?.username==="string"?b.username.trim().replace(/^@/,"").toLowerCase():"";
  if(!/^[a-zA-Z0-9_]{3,24}$/.test(username))return json({error:"invalid_username",message:"Имя пользователя должно содержать 3–24 символа: латиницу, цифры или _."},400);
  const taken=await env.DB.prepare("SELECT id FROM users WHERE username=? COLLATE NOCASE AND id<>?").bind(username,me.id).first();
  if(taken)return json({error:"username_taken",message:"Это имя пользователя уже занято."},409);
  await env.DB.prepare("UPDATE users SET username=? WHERE id=?").bind(username,me.id).run();
  return json({ok:true,username,loginExample:username+" + ваш пароль"});
 }
 if((req.method==="PATCH"||req.method==="POST")&&p==="/v1/profile/me"){
  const b=await body(req);if(!b||typeof b.bio!=="string"||b.bio.length>160)return json({error:"invalid_bio"},400);
  const now=Math.floor(Date.now()/1000);
  await env.DB.prepare("INSERT INTO user_profiles(user_id,bio,avatar_url,updated_at) VALUES(?,?,?,?) ON CONFLICT(user_id) DO UPDATE SET bio=excluded.bio,updated_at=excluded.updated_at").bind(me.id,b.bio,me.avatar_url,now).run();
  return json({ok:true});
 }
 if(req.method==="GET"&&p==="/v1/chats"){
  await ensureGlobalChat(env.DB,me);
  const r=await env.DB.prepare(`SELECT c.public_id AS id,c.type,c.title,c.is_channel AS isChannel,c.updated_at AS updatedAt,
   (SELECT m.body FROM messages m WHERE m.conversation_id=c.id AND m.deleted_at IS NULL ORDER BY m.id DESC LIMIT 1) AS lastMessage,
   (SELECT m.created_at FROM messages m WHERE m.conversation_id=c.id ORDER BY m.id DESC LIMIT 1) AS lastMessageAt
   FROM conversation_members cm JOIN conversations c ON c.id=cm.conversation_id
   WHERE cm.user_id=? ORDER BY COALESCE(lastMessageAt,c.updated_at) DESC`).bind(me.id).all();
  const items=[];
  for(const chat of r.results||[]){
   const members=await env.DB.prepare("SELECT u.public_id AS id,u.username,u.display_name AS displayName,u.avatar_url AS avatarUrl,cm.role FROM conversation_members cm JOIN users u ON u.id=cm.user_id WHERE cm.conversation_id=(SELECT id FROM conversations WHERE public_id=?)").bind(chat.id).all();
   items.push({...chat,members:members.results||[]});
  }
  return json({chats:items});
 }
 if(req.method==="POST"&&p==="/v1/chats/direct"){
  const b=await body(req);const target=typeof b?.username==="string"?b.username.trim().toLowerCase():"";
  if(!/^[a-z0-9_]{3,24}$/.test(target))return json({error:"invalid_username"},400);
  const other=await env.DB.prepare("SELECT id FROM users WHERE username=? COLLATE NOCASE").bind(target).first();
  if(!other)return json({error:"user_not_found",message:"Пользователь не найден."},404);
  if(other.id===me.id)return json({error:"self_chat"},400);
  const old=await env.DB.prepare(`SELECT c.public_id FROM conversations c
   JOIN conversation_members a ON a.conversation_id=c.id AND a.user_id=?
   JOIN conversation_members b ON b.conversation_id=c.id AND b.user_id=?
   WHERE c.type='direct' AND (SELECT COUNT(*) FROM conversation_members x WHERE x.conversation_id=c.id)=2 LIMIT 1`).bind(me.id,other.id).first();
  if(old)return json({id:old.public_id});
  const now=Math.floor(Date.now()/1000),id=rid();
  const result=await env.DB.prepare("INSERT INTO conversations(public_id,type,created_by,created_at,updated_at) VALUES(?,'direct',?,?,?)").bind(id,me.id,now,now).run();
  const cid=result.meta.last_row_id;
  await env.DB.batch([
   env.DB.prepare("INSERT INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'owner',?)").bind(cid,me.id,now),
   env.DB.prepare("INSERT INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'member',?)").bind(cid,other.id,now)
  ]);
  return json({id},201);
 }
 if(req.method==="POST"&&p==="/v1/chats/channel"){
  const b=await body(req),title=typeof b?.title==="string"?b.title.trim().slice(0,64):"";
  if(!title)return json({error:"invalid_channel",message:"Укажите название канала."},400);
  const now=Math.floor(Date.now()/1000),id=rid();
  const result=await env.DB.prepare("INSERT INTO conversations(public_id,type,title,created_by,created_at,updated_at,is_channel) VALUES(?,'group',?,?,?, ?,1)").bind(id,title,me.id,now,now).run();
  await env.DB.prepare("INSERT INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'owner',?)").bind(result.meta.last_row_id,me.id,now).run();
  return json({id,type:"channel",title},201);
 }
 if(req.method==="POST"&&p==="/v1/chats/group"){
  const b=await body(req);const title=typeof b?.title==="string"?b.title.trim().slice(0,60):"";
  const names=Array.isArray(b?.usernames)?[...new Set(b.usernames.filter(x=>typeof x==="string").map(x=>x.trim().toLowerCase()))].slice(0,49):[];
  if(!title||!names.length)return json({error:"invalid_group"},400);
  const placeholders=names.map(()=>"?").join(",");
  const found=await env.DB.prepare("SELECT id,username FROM users WHERE username COLLATE NOCASE IN ("+placeholders+")").bind(...names).all();
  if((found.results||[]).length!==names.length)return json({error:"member_not_found",message:"Один или несколько пользователей не найдены."},404);
  const now=Math.floor(Date.now()/1000),id=rid();
  const result=await env.DB.prepare("INSERT INTO conversations(public_id,type,title,created_by,created_at,updated_at) VALUES(?,'group',?,?,?,?)").bind(id,title,me.id,now,now).run();
  const cid=result.meta.last_row_id;
  await env.DB.prepare("INSERT INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'owner',?)").bind(cid,me.id,now).run();
  for(const u of found.results)await env.DB.prepare("INSERT INTO conversation_members(conversation_id,user_id,role,joined_at) VALUES(?,?,'member',?)").bind(cid,u.id,now).run();
  return json({id},201);
 }
 const match=p.match(/^\/v1\/chats\/([A-Za-z0-9_-]+)\/messages$/);
 if(match){
  const chat=await env.DB.prepare("SELECT c.id,c.type FROM conversations c JOIN conversation_members cm ON cm.conversation_id=c.id WHERE c.public_id=? AND cm.user_id=?").bind(match[1],me.id).first();
  if(!chat)return json({error:"chat_not_found"},404);
  if(req.method==="GET"){
   const after=Math.max(0,Number(new URL(req.url).searchParams.get("after"))||0);
   const rows=await env.DB.prepare("SELECT m.id,m.public_id AS publicId,m.body,m.attachment_url AS attachmentUrl,m.attachment_name AS attachmentName,m.attachment_mime AS attachmentMime,m.created_at AS createdAt,u.public_id AS senderId,u.username AS senderUsername,u.display_name AS senderName FROM messages m JOIN users u ON u.id=m.sender_user_id WHERE m.conversation_id=? AND m.deleted_at IS NULL AND m.id>? ORDER BY m.id ASC LIMIT 100").bind(chat.id,after).all();
   return json({messages:rows.results||[]});
  }
  if(req.method==="POST"){
   const b=await body(req);const content=typeof b?.body==="string"?b.body.trim():"";
   if(!content||content.length>4000)return json({error:"invalid_message",message:"Сообщение должно быть от 1 до 4000 символов."},400);
   const now=Math.floor(Date.now()/1000),pub=rid();
   const r=await env.DB.prepare("INSERT INTO messages(public_id,conversation_id,sender_user_id,body,created_at) VALUES(?,?,?,?,?)").bind(pub,chat.id,me.id,content,now).run();
   await env.DB.prepare("UPDATE conversations SET updated_at=? WHERE id=?").bind(now,chat.id).run();
   return json({id:r.meta.last_row_id,publicId:pub,createdAt:now},201);
  }
 }
 return json({error:"not_found"},404);
}
