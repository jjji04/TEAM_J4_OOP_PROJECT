package com.cinema.app;
 
import com.cinema.movie.*;
  import com.cinema.member.*;
  import com.cinema.reservation.*;
  import com.cinema.pricing.*;
 
import com.sun.net.httpserver.*;
  import java.net.*;
  import java.nio.charset.StandardCharsets;
  import java.time.*;
  import java.util.*;
  import java.io.*;
 
public class CinemaApplication {
 final MovieService movies=new MovieService();
  final MemberManager members=new MemberManager();
  final WebReservationAdapter reservations=new WebReservationAdapter(members,movies);
  final Map<String,Member> sessions=new HashMap<>();
 
 int nextMovie=4,nextScreen=4;
  final String admin=System.getenv().getOrDefault("CINEMA_ADMIN_PASSWORD","admin1234");
 
 CinemaApplication(){List<String> seats=new ArrayList<>();
 for(char r='A';r<='F';r++)for(int c=1;c<=8;c++)seats.add(""+r+c);
  for(int i=1;i<=3;i++)movies.addTheater(new Theater(i,i+"관",seats));
  String[] titles={"인터스텔라","인셉션","라라랜드"};
  int[] times={169,148,128};
  for(int i=1;i<=3;i++){Movie m=new Movie(i,titles[i-1],times[i-1],i==3?"로맨스":"SF");
 movies.addMovie(m);
 movies.addScreening(new Screening(i,m,movies.findTheater(i),LocalDate.now().plusDays(1).atTime(18,30)));
 }}
 public static void main(String[] args)throws Exception{CinemaApplication app=new CinemaApplication();
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",Integer.getInteger("cinema.port",8080)),0);
 server.createContext("/",app::handle);
 server.start();
 System.out.println("J4 CINEMA: http://localhost:"+server.getAddress().getPort());
 }
 static String e(Object o){return String.valueOf(o).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");
 }
 static Map<String,String> parse(String s){Map<String,String> p=new HashMap<>();
 if(s!=null)for(String a:s.split("&")){String[] b=a.split("=",2);
 if(b.length==2)p.merge(URLDecoder.decode(b[0],StandardCharsets.UTF_8),URLDecoder.decode(b[1],StandardCharsets.UTF_8),(x,y)->x+","+y);
 }return p;
 }
 static int n(Map<String,String> p,String k){try { return Integer.parseInt(p.getOrDefault(k,"0"));
  } catch (NumberFormatException ex) { throw new IllegalArgumentException("잘못된 요청입니다.");
  }}
 static String input(String k,String label,String type){return "<label>"+label+"<input required name='"+k+"' type='"+type+"'></label>";
 }
 static String form(String action,String body,String button){return "<form method='post' action='/"+action+"'>"+body+"<button>"+button+"</button></form>";
 }
 static String hidden(String k,Object v){return "<input type='hidden' name='"+k+"' value='"+e(v)+"'>";
 }
 void handle(HttpExchange x)throws IOException{String path=x.getRequestURI().getPath();
  Map<String,String> p=parse(x.getRequestURI().getRawQuery());
  boolean post=x.getRequestMethod().equals("POST");
 if(post)p.putAll(parse(new String(x.getRequestBody().readNBytes(65536),StandardCharsets.UTF_8)));
 String cookie=x.getRequestHeaders().getFirst("Cookie");
 String token=cookie==null?"":Arrays.stream(cookie.split("; ")).filter(s->s.startsWith("sid=")).map(s->s.substring(4)).findFirst().orElse("");
 Member m=sessions.get(token);
 StringBuilder b=new StringBuilder();
 int status=200;
 
 try{switch(path){
 case "/register": handleRegister(x,p,post,m,token,b);
  break;
 
 case "/login": m = handleLogin(x,p,post,m,token,b);
  break;
 
 case "/logout": m = handleLogout(x,p,post,m,token,b);
  break;
 
 case "/seats": handleSeats(x,p,post,m,token,b);
  break;
 
 case "/book": handleBook(x,p,post,m,token,b);
  break;
 
 case "/cancel": handleCancel(x,p,post,m,token,b);
  break;
 
 case "/mypage": handleMypage(x,p,post,m,token,b);
  break;
 
 case "/admin": handleAdmin(x,p,post,m,token,b);
  break;
 
 case "/": handleHome(x,p,post,m,token,b);
  break;
 
 default:status=404;
 b.append("<h1>페이지 없음</h1>");
 }
 }catch(Exception ex){status=400;
 b.setLength(0);
 b.append("<h1>요청을 처리할 수 없습니다</h1><p>"+e(ex.getMessage())+"</p><a href='/'>홈으로</a>");
 }
 String html="<!doctype html><html lang='ko'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>J4 CINEMA</title><style>"+CSS+"</style><header><a class='logo' href='/'>J4 CINEMA</a><nav><a href='/'>영화</a><a href='/admin'>관리자</a>"+(m==null?"<a href='/login'>로그인</a><a href='/register'>회원가입</a>":"<a href='/mypage'>마이페이지</a>"+form("logout","","로그아웃"))+"</nav></header><main>"+b+"</main><footer>J4 CINEMA · 객체지향프로그래밍 팀 프로젝트 · 가상 결제</footer><script>const rows=document.getElementById('ticketRows');if(rows){const saved=new Map();const adult=15000,youth=12000;function update(){rows.querySelectorAll('article').forEach(r=>saved.set(r.dataset.seat,[r.querySelector('[name=type]').value,r.querySelector('[name=student]').value]));const seats=[...document.querySelectorAll('[name=seat]:checked')];rows.replaceChildren();let base=0,discount=0;for(const seat of seats){const r=document.createElement('article');r.dataset.seat=seat.value;r.innerHTML='<strong></strong><label>티켓<select name=type><option value=adult>성인 15,000원</option><option value=youth>청소년 12,000원</option></select></label><label>학생 여부<select name=student><option value=no>일반</option><option value=yes>학생 (10% 할인)</option></select></label><p></p>';r.querySelector('strong').textContent=seat.value+' 좌석';const [t,d]=saved.get(seat.value)||['adult','no'];r.querySelector('[name=type]').value=t;r.querySelector('[name=student]').value=d;const price=t==='youth'?youth:adult;const off=d==='yes'?Math.floor(price/10):0;base+=price;discount+=off;r.querySelector('p').textContent=(price-off).toLocaleString()+'원';rows.append(r);}document.getElementById('total').textContent='기본 요금 '+base.toLocaleString()+'원 / 할인 -'+discount.toLocaleString()+'원 / 최종 결제액 '+(base-discount).toLocaleString()+'원';rows.closest('form').querySelector('button').disabled=seats.length===0;}document.addEventListener('change',update);update();}</script></html>";
 byte[] data=html.getBytes(StandardCharsets.UTF_8);
 x.getResponseHeaders().set("Content-Type","text/html; charset=utf-8");
 x.sendResponseHeaders(status,data.length);
 try(OutputStream out=x.getResponseBody()){out.write(data);
 }}
 private void handleRegister(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(post){Member u=members.register(p.get("name"),p.get("phone"),p.get("password"));
 b.append("<h1>가입 완료</h1><p>회원 ID: <strong>"+e(u.getId())+"</strong></p><a href='/login'>로그인</a>");
 }else b.append("<h1>회원가입</h1>"+form("register",input("name","이름","text")+input("phone","전화번호 (010-0000-0000)","tel")+input("password","비밀번호 (4자 이상)","password"),"가입"));
 
 }
 private Member handleLogin(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(post){m=members.login(p.get("id"),p.get("password"));
 String t=UUID.randomUUID().toString();
 sessions.put(t,m);
 x.getResponseHeaders().add("Set-Cookie","sid="+t+"; Path=/; HttpOnly; SameSite=Strict");
 b.append("<h1>로그인 완료</h1><a href='/'>영화 선택</a>");
 }else b.append("<h1>로그인</h1>"+form("login",input("id","회원 ID","text")+input("password","비밀번호","password"),"로그인"));
 
 return m;
 
 }
 private Member handleLogout(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(!post)throw new IllegalArgumentException("POST 필요");
 sessions.remove(token);
 m=null;
 b.append("<h1>로그아웃 완료</h1>");
 
 return m;
 
 }
 private void handleSeats(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 Screening s=movies.findScreening(n(p,"id"));
 if(s==null)throw new IllegalArgumentException("상영 없음");
 b.append("<h1>"+e(s.getMovie().getTitle())+" · 좌석 선택</h1><p>"+e(s.getStartTime())+" / "+e(s.getTheater().getName())+"</p><div class='screen'>SCREEN</div>");
 StringBuilder f=new StringBuilder(hidden("id",s.getScreeningId())+"<div class='seats'>");
 Set<String> used=reservations.occupied(s.getScreeningId());
 for(String id:s.getTheater().getSeatIds())f.append("<label class='seat'><input type='checkbox' name='seat' value='"+e(id)+"' "+(used.contains(id)?"disabled":"")+"><span>"+e(id)+"</span></label>");
 f.append("</div><h2>좌석별 티켓 및 할인</h2><div id='ticketRows'></div><p>학생 할인은 해당 좌석의 학생 여부를 선택하면 자동 적용됩니다.</p><p id='total' aria-live='polite'>예상 결제액 0원</p>");
 b.append(form("book",f.toString(),"가상 결제 및 예매"));
 if(m==null)b.append("<p>예매하려면 로그인하세요.</p>");
 
 }
 private void handleBook(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(!post||m==null)throw new IllegalArgumentException("로그인이 필요합니다.");
 Reservation r=reservations.book(m,movies.findScreening(n(p,"id")),Arrays.asList(p.getOrDefault("seat","").split(",")),Arrays.asList(p.getOrDefault("type", "").split(",")),Arrays.asList(p.getOrDefault("student", "").split(",")));
 b.append("<h1>예매 완료!</h1><p>예약번호 "+r.getReservationId()+" · "+e(r.getSeats())+" · "+r.getTotalPrice()+"원</p><a href='/mypage'>예매 내역</a>");
 
 }
 private void handleCancel(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(!post||m==null)throw new IllegalArgumentException("로그인이 필요합니다.");
 reservations.cancel(m,n(p,"id"));
 b.append("<h1>취소 완료</h1><a href='/mypage'>예매 내역</a>");
 
 }
 private void handleMypage(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(m==null)throw new IllegalArgumentException("로그인이 필요합니다.");
 b.append("<h1>마이페이지</h1><p>"+e(m.getName())+" · "+e(m.getGrade())+" · "+m.getPoints()+"P</p>");
 for(Reservation a:reservations.history(m))b.append("<article>"+e(a.getScreening().getMovie().getTitle())+" / "+e(a.getSeats())+" / "+a.getTotalPrice()+"원 / "+a.getStatus()+(a.isActive()?form("cancel",hidden("id",a.getReservationId()),"취소"):"")+"</article>");
 
 }
 private void handleAdmin(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 if(post){if(!admin.equals(p.get("key")))throw new IllegalArgumentException("관리자 암호 오류");
 String op=p.get("op");
 int id=n(p,"id");
 switch(op){case "add"->movies.addMovie(new Movie(nextMovie++,p.get("title"),n(p,"minutes"),p.get("genre")));
 case "edit"->{for(Screening s:movies.getScreenings(id))if(reservations.hasHistory(s.getScreeningId()))throw new IllegalArgumentException("예약 이력 있는 영화 수정 불가");
 movies.updateMovie(id,p.get("title"),n(p,"minutes"),p.get("genre"));
 }case "delete"->movies.removeMovie(id);
 case "schedule"->movies.addScreening(new Screening(nextScreen++,movies.findMovie(id),movies.findTheater(n(p,"theater")),LocalDateTime.parse(p.get("time"))));
 case "unschedule"->{if(reservations.hasHistory(id))throw new IllegalArgumentException("예약 이력 있는 상영 삭제 불가");
 movies.removeScreening(id);
 }case "reschedule"->{if(reservations.hasHistory(id))throw new IllegalArgumentException("예약 이력 있는 상영 변경 불가");
 movies.updateScreeningTime(id,LocalDateTime.parse(p.get("time")));
 }default->throw new IllegalArgumentException("작업 오류");
 }b.append("<p>저장 완료</p>");
 }b.append("<h1>관리자</h1><p>영화 ID와 상영 ID는 아래 목록에서 확인하세요.</p>");
 for(Movie a:movies.getMovies())b.append("<p>영화 "+a.getMovieId()+": "+e(a.getTitle())+"</p>");
 for(Screening a:movies.getAllScreenings())b.append("<p>상영 "+a.getScreeningId()+": "+e(a)+"</p>");
 for(String op:List.of("add","edit","delete","schedule","reschedule","unschedule")){String f=hidden("op",op)+input("key","관리자 암호","password");
 if(!op.equals("add"))f+=input("id",op.contains("schedule")&&!op.equals("schedule")?"상영 ID":"영화 ID","number");
 if(op.equals("add")||op.equals("edit"))f+=input("title","제목","text")+input("minutes","러닝타임","number")+input("genre","장르","text");
 if(op.equals("schedule"))f+=input("theater","상영관 ID (1~3)","number");
 if(op.equals("schedule")||op.equals("reschedule"))f+=input("time","상영 시간","datetime-local");
 b.append("<article><h3>"+Map.of("add","영화 등록","edit","영화 수정","delete","영화 삭제","schedule","상영 등록","reschedule","상영 변경","unschedule","상영 삭제").get(op)+"</h3>"+form("admin",f,"실행")+"</article>");
 }
 }
 private void handleHome(HttpExchange x, Map<String,String> p, boolean post, Member m, String token, StringBuilder b) {
 b.append("<section class='hero'><small>J4 CINEMA / NOW SHOWING</small><h1>영화의 순간을 함께.</h1><p>오늘의 이야기를 스크린에서 만나보세요.</p></section><h2>현재 상영작</h2><div class='cards'>");
 for(Movie a:movies.getMovies()){b.append("<article><div class='poster'><small>J4 ORIGINAL / "+e(a.getGenre())+"</small><h2>"+e(a.getTitle())+"</h2></div><h3>"+e(a.getTitle())+"</h3><p>"+e(a.getGenre())+" · "+a.getRunningTime()+"분</p>");
 for(Screening s:movies.getScreenings(a.getMovieId()))b.append("<p><a class='btn' href='/seats?id="+s.getScreeningId()+"'>"+e(s.getStartTime().toString().replace('T',' '))+" · "+e(s.getTheater().getName())+" 예매</a></p>");
 b.append("</article>");
 }b.append("</div>");
 
 }
 static final String CSS="*{box-sizing:border-box}body{margin:0;background:#10131c;color:#f5f2eb;font:16px system-ui,sans-serif}header{display:flex;justify-content:space-between;align-items:center;padding:20px 5%;border-bottom:1px solid #333}nav{display:flex;gap:15px;align-items:center;flex-wrap:wrap}a{color:#f5ca70;text-decoration:none}.logo{font-size:24px;font-weight:900;letter-spacing:2px}main{max-width:1100px;margin:auto;padding:32px 20px;min-height:75vh}.hero{padding:70px 35px;background:radial-gradient(ellipse at top right,#734b42,#22263a 55%,#151722);border-radius:20px}.hero h1{font-size:clamp(30px,6vw,64px);margin:15px 0}.cards{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:20px}article{background:#1c2130;border:1px solid #363b48;border-radius:14px;padding:20px;margin:12px 0}.poster{height:210px;background:linear-gradient(145deg,#353d68,#131624 65%,#a36d43);display:flex;flex-direction:column;justify-content:end;padding:20px;border-radius:10px}.poster h2{font-size:32px}button,.btn{background:#f5ca70;color:#171a22;border:0;border-radius:8px;padding:11px 16px;font-weight:700;cursor:pointer;display:inline-block}label{display:block;margin:12px 0}input,select{padding:10px;border-radius:6px;border:1px solid #555;background:#242938;color:white;margin:6px}label input:not([type=checkbox]),select{display:block;width:min(100%,400px)}.screen{text-align:center;background:#b9c5d8;color:#111;padding:12px;margin:25px auto;max-width:500px;border-radius:50% 50% 0 0}.seats{display:grid;grid-template-columns:repeat(8,1fr);gap:8px;max-width:500px;margin:auto}.seat{margin:0}.seat input{position:absolute;opacity:0}.seat span{display:block;text-align:center;padding:12px 2px;background:#343e56;border-radius:7px;cursor:pointer}.seat input:checked+span{background:#f5ca70;color:#111}.seat input:disabled+span{background:#555;color:#aaa;cursor:not-allowed}.seat input:focus-visible+span{outline:2px solid white}footer{text-align:center;color:#aaa;padding:25px}nav form{margin:0}";
 
}
