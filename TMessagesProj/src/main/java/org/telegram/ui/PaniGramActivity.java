package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PaniGramActivity extends Activity {
    private static final String API = "https://panigram-api.verulka1997.workers.dev";
    private static final String PREFS = "panigram_session";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LinearLayout root, panel;
    private EditText username, password;
    private TextView message;
    private boolean registerMode = false;
    private String token;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(13,15,22));
        getWindow().setNavigationBarColor(Color.rgb(13,15,22));
        token = getSharedPreferences(PREFS, MODE_PRIVATE).getString("token", null);
        if (token != null) verifySession(); else showAuth();
    }

    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private void base(String subtitle) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(28), dp(24), dp(28));
        root.setBackgroundColor(Color.rgb(13, 17, 24));
        setContentView(root);

        TextView mark = text("P", 26, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        GradientDrawable markBg = bg(Color.rgb(42, 139, 235), dp(22));
        mark.setBackground(markBg);
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        markLp.bottomMargin = dp(20);
        root.addView(mark, markLp);

        TextView logo = text("PaniGram", 30, Color.WHITE, true);
        logo.setGravity(Gravity.CENTER);
        root.addView(logo, new LinearLayout.LayoutParams(-1, -2));

        TextView sub = text(subtitle, 15, Color.rgb(157, 170, 188), false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(9);
        sp.bottomMargin = dp(28);
        root.addView(sub, sp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(18), dp(18), dp(18));
        panel.setBackground(bg(Color.rgb(25, 31, 41), dp(18)));
        root.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        message = text("", 13, Color.rgb(255, 135, 135), false);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.bottomMargin = dp(12);
        panel.addView(message, mp);
    }
    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.rgb(125, 137, 154));
        e.setHint(hint);
        e.setTextSize(16);
        e.setInputType(inputType);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setIncludeFontPadding(false);
        e.setPadding(dp(16), 0, dp(16), 0);
        e.setBackground(bg(Color.rgb(36, 44, 57), dp(12)));
        e.setMinHeight(dp(52));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(54));
        p.bottomMargin = dp(10);
        panel.addView(e, p);
        return e;
    }
    private TextView button(String label, Runnable action) {
        TextView b = text(label, 15, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(bg(Color.rgb(42, 139, 235), dp(12)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(50));
        p.topMargin = dp(8);
        panel.addView(b, p);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private void showAuth() {
        base(registerMode ? "Создай свой аккаунт" : "Общайся без границ");
        username=field("Логин (3–24 символа)", android.text.InputType.TYPE_CLASS_TEXT);
        username.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        password=field("Пароль (минимум 10 символов)", android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        button(registerMode ? "Создать аккаунт" : "Войти", () -> submit());
        TextView switcher = button(registerMode ? "У меня уже есть аккаунт" : "Создать аккаунт", () -> {
            registerMode = !registerMode;
            showAuth();
        });
        switcher.setBackground(bg(Color.rgb(42, 49, 65), dp(12)));
    }
    private void submit() {
        String u=username.getText().toString().trim(), p=password.getText().toString();
        if (!u.matches("[A-Za-z0-9_]{3,24}")) { message.setText("Логин: латиница, цифры и _, от 3 до 24 символов."); return; }
        if (p.length()<10 || p.length()>128) { message.setText("Пароль должен содержать от 10 до 128 символов."); return; }
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(password.getWindowToken(),0);
        message.setText("Подключаемся...");
        String path=registerMode?"/v1/auth/register":"/v1/auth/login";
        JSONObject body=new JSONObject(); try { body.put("username",u); body.put("password",p); } catch(Exception ignored){}
        request("POST",path,body,null,result -> {
            try {
                token=result.getString("token");
                JSONObject account=result.getJSONObject("user");
                getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("token",token).putString("public_id",account.optString("id","")).putString("username",account.optString("username","")).apply();
                showChats();
            } catch(Exception e) { message.setText("Не удалось прочитать ответ сервера."); }
        }, error -> message.setText(error));
    }
    private interface Success { void done(JSONObject data); }
    private interface Failure { void fail(String error); }
    private void request(String method,String path,JSONObject body,String auth,Success success,Failure failure) {
        io.execute(() -> {
            HttpURLConnection c=null;
            try {
                c=(HttpURLConnection)new URL(API+path).openConnection(); c.setRequestMethod(method);
                c.setConnectTimeout(15000); c.setReadTimeout(15000); c.setRequestProperty("Accept","application/json");
                if(auth!=null)c.setRequestProperty("Authorization","Bearer "+auth);
                if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
                int code=c.getResponseCode(); InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();
                ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] buf=new byte[2048]; int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
                JSONObject data=new JSONObject(out.toString("UTF-8"));
                runOnUiThread(() -> { if(code>=200&&code<300)success.done(data); else failure.fail(data.optString("message","Ошибка запроса")); });
            } catch(Exception e){runOnUiThread(() -> failure.fail("Нет соединения с сервером. Проверь интернет и попробуй снова."));}
            finally {if(c!=null)c.disconnect();}
        });
    }
    private void verifySession() {
        request("GET","/v1/me",null,token,data -> {
            try { JSONObject user=data.getJSONObject("user"); getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("public_id",user.optString("id","")).putString("username",user.optString("username","")).apply(); showChats(); } catch(Exception e){logoutLocal();}
        }, error -> logoutLocal());
    }
    private void showProfile(JSONObject user) {
        baseMain("Профиль");
        addPanelText(user.optString("displayName", user.optString("username","PaniGram")),22,Color.WHITE);
        addPanelText("Мой PaniGram ID: "+user.optString("id","—"),14,Color.rgb(160,168,184));
        addPanelText("@"+user.optString("username",""),14,Color.rgb(190,199,216));
        button("Баланс PaniStars", () -> showWallet());
        button("Магазин подарков", () -> showGiftCatalog());
        button("Моя коллекция", () -> showInventory());
        button("Выйти из аккаунта", () -> {
            request("POST","/v1/auth/logout",new JSONObject(),token,data -> logoutLocal(),error -> logoutLocal());
        }).setBackground(bg(Color.rgb(65,72,89),dp(14)));
    }

    private void baseMain(String title) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(13,17,24));
        root.setPadding(dp(12),dp(8),dp(12),dp(8));
        setContentView(root);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8),dp(10),dp(8),dp(12));
        TextView logo = text("P",20,Color.WHITE,true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(bg(Color.rgb(42,139,235),dp(12)));
        toolbar.addView(logo,new LinearLayout.LayoutParams(dp(40),dp(40)));
        TextView heading = text(title,22,Color.WHITE,true);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0,-2,1);
        hp.leftMargin=dp(12);
        toolbar.addView(heading,hp);
        TextView newChat = text("+",30,Color.WHITE,false);
        newChat.setGravity(Gravity.CENTER);
        toolbar.addView(newChat,new LinearLayout.LayoutParams(dp(44),dp(44)));
        newChat.setOnClickListener(v -> promptDirectChat());
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(8),dp(8),dp(8),dp(16));
        scroll.addView(panel,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        message = text("",13,Color.rgb(255,135,135),false);
        panel.addView(message,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(0,dp(8),0,dp(4));
        TextView chats = navItem("Чаты", true);
        TextView contacts = navItem("Контакты", false);
        TextView settings = navItem("Настройки", false);
        TextView profileTab = navItem("Профиль", false);
        nav.addView(chats,new LinearLayout.LayoutParams(0,dp(54),1));
        nav.addView(contacts,new LinearLayout.LayoutParams(0,dp(54),1));
        nav.addView(settings,new LinearLayout.LayoutParams(0,dp(54),1));
        nav.addView(profileTab,new LinearLayout.LayoutParams(0,dp(54),1));
        chats.setOnClickListener(v -> showChats());
        contacts.setOnClickListener(v -> showContacts());
        settings.setOnClickListener(v -> showSettings());
        profileTab.setOnClickListener(v -> loadProfile());
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
    }

    private TextView navItem(String label, boolean selected) {
        TextView item=text(label,12,selected?Color.rgb(42,139,235):Color.rgb(155,166,184),selected);
        item.setGravity(Gravity.CENTER);
        return item;
    }

    private void loadProfile() {
        request("GET","/v1/me",null,token,data -> {
            JSONObject user=data.optJSONObject("user");
            showProfile(user==null?new JSONObject():user);
        },error -> {
            if(error.toLowerCase().contains("войти")) logoutLocal();
            else Toast.makeText(this,error,Toast.LENGTH_LONG).show();
        });
    }

    private void showContacts() {
        baseMain("Контакты");
        addPanelText("Контакты PaniGram",20,Color.WHITE);
        addPanelText("Найди пользователя по логину и начни переписку.",14,Color.rgb(160,168,184));
        button("Найти пользователя",()->promptDirectChat());
    }

    private void showSettings() {
        baseMain("Настройки");
        addPanelText("АККАУНТ",12,Color.rgb(145,155,174));
        settingRow("Конфиденциальность","Время захода, устройства, ключи доступа","privacy");
        settingRow("Уведомления","Звуки, звонки, счётчик сообщений","notifications");
        settingRow("Данные и память","Настройки загрузки медиафайлов","data");
        settingRow("Папки с чатами","Сортировка чатов по папкам","folders");
        settingRow("Устройства","Управление активными сеансами","devices");
        settingRow("Энергосбережение","Экономия энергии при низком заряде","power");
        settingRow("Язык","Русский","language");
        addPanelText(" ",8,Color.WHITE);
        addPanelText("СЕРВИСЫ",12,Color.rgb(145,155,174));
        settingRow("Деньги","Баланс PaniStars","wallet");
        settingRow("PaniGram Premium","Подписка и преимущества","premium");
        settingRow("Звёзды PaniGram","Баланс и операции","stars");
        settingRow("PaniGram для бизнеса","Инструменты для бизнеса","business");
        settingRow("Отправить подарок","Подарки пользователям","gifts");
        addPanelText("ПОМОЩЬ",12,Color.rgb(145,155,174));
        settingRow("Вопросы PaniGram","Помощь и поддержка","help");
        settingRow("О приложении","Версия и информация","about");
    }

    private void settingRow(String title,String subtitle,String action) {
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14),dp(13),dp(14),dp(13));
        row.setBackground(bg(Color.rgb(25,27,31),dp(15)));
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);
        rp.bottomMargin=dp(7);
        panel.addView(row,rp);
        TextView name=text(title,16,Color.WHITE,true);
        row.addView(name);
        TextView detail=text(subtitle,13,Color.rgb(135,137,143),false);
        LinearLayout.LayoutParams dpv=new LinearLayout.LayoutParams(-1,-2);
        dpv.topMargin=dp(6);
        row.addView(detail,dpv);
        row.setOnClickListener(v -> {
            if("wallet".equals(action)||"stars".equals(action)) showWallet();
            else if("gifts".equals(action)) showGiftCatalog();
            else if("about".equals(action)) {
                baseMain("О приложении");
                addPanelText("PaniGram",22,Color.WHITE);
                addPanelText("Независимый мессенджер.",14,Color.rgb(160,168,184));
            } else Toast.makeText(this,"Этот раздел подключим следующим этапом.",Toast.LENGTH_SHORT).show();
        });
    }

    private void showChats() {
        baseMain("PaniGram");
        message.setText("Загружаем чаты...");
        request("GET","/v1/chats",null,token,data -> {
            panel.removeAllViews();
            JSONArray chats=data.optJSONArray("chats");
            if(chats==null || chats.length()==0) addPanelText("Пока нет переписок. Начни новый чат по логину пользователя.",14,Color.rgb(190,199,216));
            if(chats!=null) for(int i=0;i<chats.length();i++) {
                JSONObject chat=chats.optJSONObject(i); if(chat==null) continue;
                String id=chat.optString("id","");
                String title=chat.optString("title","");
                if(title.isEmpty()) {
                    JSONArray members=chat.optJSONArray("members");
                    if(members!=null) for(int j=0;j<members.length();j++) {
                        JSONObject member=members.optJSONObject(j);
                        if(member!=null && !member.optString("id").equals(userPublicId())) {
                            title="@"+member.optString("username","пользователь"); break;
                        }
                    }
                }
                if(title.isEmpty()) title="Чат PaniGram";
                String last=chat.optString("lastMessage","");
                final String chatTitle=title;
                button(chatTitle+(last.isEmpty()?"":"\n"+last), () -> showChat(id,chatTitle));
            }
            button("Новый личный чат", () -> promptDirectChat());
        },error -> message.setText(error));
    }
    private String userPublicId() {
        return getSharedPreferences(PREFS,MODE_PRIVATE).getString("public_id","");
    }
    private void promptDirectChat() {
        EditText input=new EditText(this); input.setSingleLine(true); input.setHint("Логин пользователя");
        new AlertDialog.Builder(this).setTitle("Новый чат").setView(input)
            .setNegativeButton("Отмена",null).setPositiveButton("Создать",(d,w)->{
                JSONObject b=new JSONObject(); try { b.put("username",input.getText().toString().trim()); } catch(Exception ignored) {}
                request("POST","/v1/chats/direct",b,token,result->showChat(result.optString("id"),"Переписка"),error->Toast.makeText(this,error,Toast.LENGTH_LONG).show());
            }).show();
    }
    private void showChat(String chatId,String title) {
        baseMain(title);
        LinearLayout messages=new LinearLayout(this); messages.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(this); scroll.addView(messages);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,0,1); panel.addView(scroll,sp);
        EditText input=new EditText(this); input.setSingleLine(false); input.setMinHeight(dp(48)); input.setHint("Сообщение...");
        panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
        button("Отправить",()->{
            String value=input.getText().toString().trim(); if(value.isEmpty())return;
            JSONObject b=new JSONObject(); try{b.put("body",value);}catch(Exception ignored){}
            request("POST","/v1/chats/"+chatId+"/messages",b,token,result->{input.setText("");loadChatMessages(chatId,messages,scroll);},error->Toast.makeText(this,error,Toast.LENGTH_LONG).show());
        });
        button("Обновить сообщения",()->loadChatMessages(chatId,messages,scroll));
        button("Назад к чатам",()->showChats());
        loadChatMessages(chatId,messages,scroll);
    }
    private void loadChatMessages(String chatId,LinearLayout messages,ScrollView scroll) {
        request("GET","/v1/chats/"+chatId+"/messages",null,token,data->{
            messages.removeAllViews(); JSONArray rows=data.optJSONArray("messages");
            if(rows==null||rows.length()==0) addChatLine(messages,"Пока нет сообщений.");
            else for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i); if(row==null)continue;
                addChatLine(messages,row.optString("senderName",row.optString("senderUsername","Пользователь"))+": "+row.optString("body",""));
            }
            scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
        },error->Toast.makeText(this,error,Toast.LENGTH_LONG).show());
    }
    private void addChatLine(LinearLayout list,String value) {
        TextView t=text(value,14,Color.WHITE,false); t.setPadding(dp(10),dp(10),dp(10),dp(10));
        t.setBackground(bg(Color.rgb(36,44,57),dp(12)));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.bottomMargin=dp(7); list.addView(t,p);
    }

    private void showWallet() {
        baseMain("PaniStars");
        message.setText("Загружаем баланс...");
        request("GET","/v1/wallet",null,token,data -> {
            panel.removeAllViews();
            TextView title=text("ТВОЙ БАЛАНС",12,Color.rgb(143,153,174),true); title.setGravity(Gravity.CENTER);
            panel.addView(title);
            TextView balance=text(data.optString("balance","0")+" PaniStars",28,Color.WHITE,true); balance.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2); bp.topMargin=14; bp.bottomMargin=18; panel.addView(balance,bp);
            TextView history=text("Последние операции",16,Color.WHITE,true); panel.addView(history);
            JSONArray rows=data.optJSONArray("transactions");
            if(rows==null || rows.length()==0) addPanelText("Пока операций нет.",14,Color.rgb(160,168,184));
            else for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row!=null) addPanelText(row.optString("description",row.optString("type"))+" · "+(row.optInt("amount")>0?"+":"")+row.optInt("amount")+" PaniStars",14,Color.rgb(190,199,216));
            }
            button("Назад в профиль", () -> verifySession());
        },error -> message.setText(error));
    }

    private void showGiftCatalog() {
        baseMain("Подарки");
        message.setText("Загружаем каталог...");
        request("GET","/v1/gifts/catalog",null,token,data -> {
            panel.removeAllViews();
            JSONArray items=data.optJSONArray("items");
            if(items==null || items.length()==0) addPanelText("Каталог пока наполняется. Скоро здесь появятся подарки.",15,Color.rgb(190,199,216));
            else for(int i=0;i<items.length();i++){
                JSONObject gift=items.optJSONObject(i);
                if(gift==null) continue;
                String name=gift.optString("name","Подарок");
                int price=gift.optInt("pricePaniStars",0);
                addPanelText(name+(gift.optBoolean("isCollectible")?" · Коллекционный":""),16,Color.WHITE);
                String rarity=gift.optString("rarity","");
                if(!rarity.isEmpty()) addPanelText("Редкость: "+rarity,12,Color.rgb(160,168,184));
                button("Купить · "+price+" PaniStars", () -> purchaseGift(gift.optInt("id")));
            }
            button("Обновить баланс", () -> showWallet());
            button("Назад в профиль", () -> verifySession());
        },error -> message.setText(error));
    }

    private void purchaseGift(int giftId) {
        if(giftId<=0) return;
        JSONObject body=new JSONObject();
        try { body.put("giftId",giftId); } catch(Exception ignored) {}
        request("POST","/v1/gifts/purchase",body,token,data -> showInventory(),error -> message.setText(error));
    }

    private void showInventory() {
        baseMain("Коллекция");
        message.setText("Загружаем подарки...");
        request("GET","/v1/gifts/inventory",null,token,data -> {
            panel.removeAllViews();
            JSONArray gifts=data.optJSONArray("gifts");
            if(gifts==null || gifts.length()==0) addPanelText("У тебя пока нет подарков.",15,Color.rgb(190,199,216));
            else for(int i=0;i<gifts.length();i++){
                JSONObject gift=gifts.optJSONObject(i);
                if(gift==null) continue;
                addPanelText(gift.optString("name","Подарок")+(gift.optBoolean("isCollectible")?" · NFT":""),
                    16,Color.WHITE);
                addPanelText("Номер: "+gift.optString("uniqueNumber",gift.optString("publicId","—")),
                    12,Color.rgb(160,168,184));
                if(!gift.optBoolean("isCollectible")) {
                    int instanceId=gift.optInt("instanceId");
                    button("Улучшить до NFT", () -> upgradeGift(instanceId));
                }
            }
            button("Крафт подарков", () -> showCraftRecipes());
            button("Магазин подарков", () -> showGiftCatalog());
            button("Баланс PaniStars", () -> showWallet());
            button("Назад в профиль", () -> verifySession());
        },error -> message.setText(error));
    }


    private void upgradeGift(int instanceId) {
        if(instanceId<=0) return;
        JSONObject body=new JSONObject();
        try { body.put("instanceId",instanceId); } catch(Exception ignored) {}
        request("POST","/v1/gifts/upgrade",body,token,data -> showInventory(),error -> {
            addPanelText(error,13,Color.rgb(255,135,135));
        });
    }

    private void showCraftRecipes() {
        base("Крафт коллекционных подарков");
        message.setText("Загружаем рецепты...");
        request("GET","/v1/gifts/recipes",null,token,data -> {
            panel.removeAllViews();
            JSONArray recipes=data.optJSONArray("craft");
            if(recipes==null || recipes.length()==0) {
                addPanelText("Пока нет доступных рецептов крафта.",15,Color.rgb(190,199,216));
            } else {
                for(int i=0;i<recipes.length();i++) {
                    JSONObject recipe=recipes.optJSONObject(i);
                    if(recipe==null) continue;
                    addPanelText(recipe.optString("name","Рецепт крафта"),16,Color.WHITE);
                    JSONArray inputs=recipe.optJSONArray("inputs");
                    StringBuilder ingredients=new StringBuilder("Нужно: ");
                    int total=0;
                    if(inputs!=null) for(int k=0;k<inputs.length();k++) {
                        JSONObject input=inputs.optJSONObject(k);
                        if(input==null) continue;
                        if(total>0) ingredients.append(", ");
                        ingredients.append(input.optString("name","Подарок"))
                            .append(" × ").append(input.optInt("quantity",1));
                        total+=input.optInt("quantity",1);
                    }
                    addPanelText(ingredients.toString(),12,Color.rgb(160,168,184));
                    final int recipeId=recipe.optInt("id");
                    final int requiredCount=total;
                    button("Выбрать подарки для крафта", () -> chooseCraftInputs(recipeId,requiredCount));
                }
            }
            button("Назад в коллекцию", () -> showInventory());
        },error -> message.setText(error));
    }

    private void chooseCraftInputs(int recipeId,int requiredCount) {
        request("GET","/v1/gifts/inventory",null,token,data -> {
            JSONArray gifts=data.optJSONArray("gifts");
            java.util.ArrayList<JSONObject> eligible=new java.util.ArrayList<>();
            java.util.ArrayList<String> labels=new java.util.ArrayList<>();
            if(gifts!=null) for(int i=0;i<gifts.length();i++) {
                JSONObject gift=gifts.optJSONObject(i);
                if(gift!=null && gift.optBoolean("isCollectible")) {
                    eligible.add(gift);
                    labels.add(gift.optString("name","Подарок")+" · "+gift.optString("uniqueNumber",gift.optString("publicId","")));
                }
            }
            if(eligible.size()<requiredCount) {
                addPanelText("Для этого рецепта недостаточно коллекционных подарков.",13,Color.rgb(255,135,135));
                return;
            }
            String[] options=labels.toArray(new String[0]);
            boolean[] checked=new boolean[options.length];
            new AlertDialog.Builder(this)
                .setTitle("Выбери "+requiredCount+" подарка")
                .setMultiChoiceItems(options,checked,(dialog,which,isChecked)->checked[which]=isChecked)
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Создать", (dialog,which)->{
                    JSONArray selected=new JSONArray();
                    int count=0;
                    for(int i=0;i<checked.length;i++) if(checked[i]) {
                        selected.put(eligible.get(i).optInt("instanceId"));
                        count++;
                    }
                    if(count!=requiredCount) {
                        Toast.makeText(this,"Нужно выбрать ровно "+requiredCount+" подарка.",Toast.LENGTH_LONG).show();
                        return;
                    }
                    JSONObject body=new JSONObject();
                    try { body.put("recipeId",recipeId); body.put("instanceIds",selected); } catch(Exception ignored) {}
                    request("POST","/v1/gifts/craft",body,token,result->showInventory(),error->
                        Toast.makeText(this,error,Toast.LENGTH_LONG).show());
                }).show();
        },error->Toast.makeText(this,error,Toast.LENGTH_LONG).show());
    }

    private void addPanelText(String value,int size,int color) {
        TextView t=text(value,size,color,false);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=8; p.bottomMargin=4; panel.addView(t,p);
    }

    private void logoutLocal() {
        getSharedPreferences(PREFS,MODE_PRIVATE).edit().remove("token").apply(); token=null; registerMode=false; showAuth();
    }
    @Override protected void onDestroy(){super.onDestroy();io.shutdown();}
}
