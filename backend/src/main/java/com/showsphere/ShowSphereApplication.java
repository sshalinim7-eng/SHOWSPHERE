package com.showsphere;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.nio.file.*;
import java.io.*;

@SpringBootApplication
public class ShowSphereApplication {
 public static void main(String[] args){SpringApplication.run(ShowSphereApplication.class,args);}
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
}

@RestController
@RequestMapping("/api")
class ApiController {
 private final JdbcTemplate db; private final PasswordEncoder encoder; private final SecureRandom random=new SecureRandom();
 ApiController(JdbcTemplate db,PasswordEncoder encoder){this.db=db;this.encoder=encoder;}
 private Map<String,Object> row(String sql,Object...args){List<Map<String,Object>> r=db.queryForList(sql,args);return r.isEmpty()?null:r.get(0);}
 private List<Map<String,Object>> rows(String sql,Object...args){return db.queryForList(sql,args);}
 private long uid(HttpSession s){Object v=s.getAttribute("uid");if(v==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Please log in first.");return ((Number)v).longValue();}
 private void admin(HttpSession s){uid(s);if(!"ADMIN".equals(s.getAttribute("role")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Administrator access required.");}
 private void notify(long user,String title,String message,String type){db.update("INSERT INTO notifications(user_id,title,message,notification_type) VALUES(?,?,?,?)",user,title,message,type);}
 
  @PostMapping("/auth/register")
  ResponseEntity<?> register(@RequestBody Map<String,Object> b) {
      String name = str(b, "name");
      String email = str(b, "email").toLowerCase(Locale.ROOT);
      String pass = str(b, "password");

      if (name.isBlank() ||
          !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$") ||
          pass.length() < 8) {
          throw new ResponseStatusException(
              HttpStatus.BAD_REQUEST,
              "Enter a name, valid email and password of at least 8 characters."
          );
      }

      if (row("SELECT id FROM users WHERE email=?", email) != null) {
          throw new ResponseStatusException(
              HttpStatus.CONFLICT,
              "Email is already registered."
          );
      }

      db.update(
          "INSERT INTO users(name,email,password,role) VALUES(?,?,?,'USER')",
          name, email, encoder.encode(pass)
      );

      return ResponseEntity.ok(
          Map.of("message", "Registration successful. Please log in.")
      );
  }

 @PostMapping("/auth/login") Map<String,Object> login(@RequestBody Map<String,Object>b,HttpSession s){String email=str(b,"email").toLowerCase(Locale.ROOT);Map<String,Object> u=row("SELECT * FROM users WHERE email=?",email);if(u==null||!encoder.matches(str(b,"password"),String.valueOf(u.get("password"))))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password.");s.setAttribute("uid",((Number)u.get("id")).longValue());s.setAttribute("role",u.get("role"));s.setAttribute("name",u.get("name"));return Map.of("id",u.get("id"),"name",u.get("name"),"email",u.get("email"),"role",u.get("role"));}
 @PostMapping("/auth/logout") Map<String,String> logout(HttpSession s){s.invalidate();return Map.of("message","Logged out.");}
 @GetMapping("/auth/me") Map<String,Object> me(HttpSession s){long id=uid(s);return row("SELECT id,name,email,role,created_at FROM users WHERE id=?",id);}
 @GetMapping("/events") List<Map<String,Object>> events(@RequestParam(required=false)String search,@RequestParam(required=false)String category,@RequestParam(required=false)String city,@RequestParam(defaultValue="date")String sort){StringBuilder q=new StringBuilder("SELECT * FROM events WHERE 1=1");List<Object>a=new ArrayList<>();if(search!=null&&!search.isBlank()){q.append(" AND (LOWER(title) LIKE ? OR LOWER(description) LIKE ?)");a.add("%"+search.toLowerCase()+"%");a.add("%"+search.toLowerCase()+"%");}if(category!=null&&!category.isBlank()){q.append(" AND category=?");a.add(category);}if(city!=null&&!city.isBlank()){q.append(" AND city=?");a.add(city);}q.append(switch(sort){case "price"->" ORDER BY price ASC";case "price-desc"->" ORDER BY price DESC";default->" ORDER BY event_date ASC,event_time ASC";});return rows(q.toString(),a.toArray());}
 @GetMapping("/events/{id}") Map<String,Object> event(@PathVariable long id){Map<String,Object> e=row("SELECT * FROM events WHERE id=?",id);if(e==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Event not found.");return e;}
 @PostMapping("/bookings") @Transactional Map<String,Object> book(@RequestBody Map<String,Object>b,HttpSession s){long user=uid(s);long eventId=num(b,"eventId");int qty=(int)num(b,"quantity");if(qty<1||qty>20)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose between 1 and 20 tickets.");int changed=db.update("UPDATE events SET seats_available=seats_available-? WHERE id=? AND seats_available>=?",qty,eventId,qty);if(changed!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Event not found or not enough seats available.");Map<String,Object>e=row("SELECT * FROM events WHERE id=?",eventId);double price=((Number)e.get("price")).doubleValue(),total=Math.round(price*qty*100.0)/100.0;String code="SS-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);db.update("INSERT INTO bookings(booking_code,user_id,event_id,ticket_quantity,price_per_ticket,total_amount) VALUES(?,?,?,?,?,?)",code,user,eventId,qty,price,total);Map<String,Object> result=row("SELECT * FROM bookings WHERE booking_code=?",code);notify(user,"Booking confirmed","Your booking "+code+" is confirmed.","BOOKING");return result;}
 @GetMapping("/bookings") List<Map<String,Object>> bookings(HttpSession s){return rows("SELECT b.*,e.title AS event_title,e.city,e.venue,e.event_date,e.event_time FROM bookings b JOIN events e ON e.id=b.event_id WHERE b.user_id=? ORDER BY b.created_at DESC",uid(s));}
 @GetMapping("/bookings/{id}") Map<String,Object> booking(@PathVariable long id,HttpSession s){Map<String,Object>b=row("SELECT b.*,e.title AS event_title,e.city,e.venue,e.event_date,e.event_time,u.name AS customer_name FROM bookings b JOIN events e ON e.id=b.event_id JOIN users u ON u.id=b.user_id WHERE b.id=? AND b.user_id=?",id,uid(s));if(b==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found.");return b;}
 @PostMapping("/bookings/{id}/cancellation") Map<String,Object> cancel(@PathVariable long id,@RequestBody Map<String,Object>b,HttpSession s){long user=uid(s);Map<String,Object>booking=row("SELECT * FROM bookings WHERE id=? AND user_id=?",id,user);if(booking==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found.");if(!"CONFIRMED".equals(booking.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"This booking cannot be cancelled in its current status.");String reason=str(b,"reason").trim();if(reason.length()<5)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Please provide a cancellation reason (at least 5 characters).");db.update("INSERT INTO cancellation_requests(booking_id,user_id,reason) VALUES(?,?,?)",id,user,reason);db.update("UPDATE bookings SET status='CANCELLATION_PENDING' WHERE id=?",id);notify(user,"Cancellation requested","Your cancellation request is pending review.","CANCELLATION");return row("SELECT * FROM cancellation_requests WHERE booking_id=? AND user_id=? ORDER BY id DESC LIMIT 1",id,user);}
 @PostMapping("/groups") @Transactional Map<String,Object> group(@RequestBody Map<String,Object>b,HttpSession s){long user=uid(s),bookingId=num(b,"bookingId");Map<String,Object> bk=row("SELECT * FROM bookings WHERE id=? AND user_id=?",bookingId,user);if(bk==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Booking not found.");String name=str(b,"groupName").trim();Object membersObj=b.get("members");if(name.isBlank()||!(membersObj instanceof List<?> members)||members.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Group name and at least one member are required.");if(row("SELECT id FROM group_bookings WHERE booking_id=?",bookingId)!=null)throw new ResponseStatusException(HttpStatus.CONFLICT,"A group already exists for this booking.");int count=members.size();if(count>500)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"A group can contain at most 500 members.");for(Object member:members)if(String.valueOf(member).trim().isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Member names cannot be blank.");double total=((Number)bk.get("total_amount")).doubleValue();List<Double> contributions=splitViaC(total,count);db.update("INSERT INTO group_bookings(group_name,booking_id,created_by,total_amount,member_count) VALUES(?,?,?,?,?)",name,bookingId,user,total,count);Map<String,Object> g=row("SELECT * FROM group_bookings WHERE booking_id=?",bookingId);long gid=((Number)g.get("id")).longValue();for(int i=0;i<count;i++){String mn=String.valueOf(members.get(i)).trim();if(mn.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Member names cannot be blank.");db.update("INSERT INTO group_members(group_booking_id,member_name,contribution) VALUES(?,?,?)",gid,mn,contributions.get(i));}notify(user,"Group booking created","Group '"+name+"' has been created.","GROUP");return groupSummary(gid,user);}
 private Map<String,Object> groupSummary(long gid,long user){Map<String,Object>g=row("SELECT g.* FROM group_bookings g JOIN bookings b ON b.id=g.booking_id WHERE g.id=? AND g.created_by=?",gid,user);if(g==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Group booking not found.");g.put("members",rows("SELECT * FROM group_members WHERE group_booking_id=? ORDER BY id",gid));return g;}
 @GetMapping("/groups") List<Map<String,Object>> groups(HttpSession s){return rows("SELECT g.*,b.booking_code FROM group_bookings g JOIN bookings b ON b.id=g.booking_id WHERE g.created_by=? ORDER BY g.id DESC",uid(s));}
 @GetMapping("/groups/{id}") Map<String,Object> getGroup(@PathVariable long id,HttpSession s){return groupSummary(id,uid(s));}
 @PatchMapping("/groups/{groupId}/members/{memberId}") Map<String,Object> paid(@PathVariable long groupId,@PathVariable long memberId,@RequestBody Map<String,Object>b,HttpSession s){long user=uid(s);groupSummary(groupId,user);String status=str(b,"paymentStatus");if(!List.of("PAID","PENDING").contains(status))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid payment status.");int n=db.update("UPDATE group_members SET payment_status=? WHERE id=? AND group_booking_id=?",status,memberId,groupId);if(n==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Group member not found.");notify(user,"Group updated","A group member payment status was updated.","GROUP");return groupSummary(groupId,user);}
 @GetMapping("/notifications") List<Map<String,Object>> notifications(HttpSession s){return rows("SELECT * FROM notifications WHERE user_id=? ORDER BY id DESC",uid(s));}
 @PatchMapping("/notifications/{id}/read") Map<String,String> read(@PathVariable long id,HttpSession s){int n=db.update("UPDATE notifications SET is_read=1 WHERE id=? AND user_id=?",id,uid(s));if(n==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Notification not found.");return Map.of("message","Notification marked as read.");}
 @GetMapping("/admin/stats") Map<String,Object> stats(HttpSession s){admin(s);return Map.of("users",row("SELECT COUNT(*) n FROM users WHERE role='USER'").get("n"),"events",row("SELECT COUNT(*) n FROM events").get("n"),"bookings",row("SELECT COUNT(*) n FROM bookings").get("n"),"revenue",row("SELECT COALESCE(SUM(total_amount),0) n FROM bookings WHERE status='CONFIRMED'").get("n"));}
 @GetMapping("/admin/users") List<Map<String,Object>> users(HttpSession s){admin(s);return rows("SELECT id,name,email,role,created_at FROM users ORDER BY id DESC");}
 @GetMapping("/admin/bookings") List<Map<String,Object>> allBookings(HttpSession s){admin(s);return rows("SELECT b.*,u.name customer_name,u.email,e.title event_title FROM bookings b JOIN users u ON u.id=b.user_id JOIN events e ON e.id=b.event_id ORDER BY b.id DESC");}
 @GetMapping("/admin/cancellations") List<Map<String,Object>> cancellations(HttpSession s){admin(s);return rows("SELECT c.*,b.booking_code,u.name customer_name,e.title event_title FROM cancellation_requests c JOIN bookings b ON b.id=c.booking_id JOIN users u ON u.id=c.user_id JOIN events e ON e.id=b.event_id ORDER BY c.id DESC");}
 @PostMapping("/admin/cancellations/{id}/decision") @Transactional Map<String,Object> decide(@PathVariable long id,@RequestBody Map<String,Object>b,HttpSession s){admin(s);String decision=str(b,"decision"),comment=str(b,"comment");Map<String,Object>c=row("SELECT * FROM cancellation_requests WHERE id=?",id);if(c==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Request not found.");if(!"PENDING".equals(c.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Request already reviewed.");if(!List.of("APPROVED","REJECTED").contains(decision))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Decision must be APPROVED or REJECTED.");db.update("UPDATE cancellation_requests SET status=?,admin_comment=?,reviewed_at=CURRENT_TIMESTAMP WHERE id=?",decision,comment,id);long bid=((Number)c.get("booking_id")).longValue(),user=((Number)c.get("user_id")).longValue();if(decision.equals("APPROVED")){db.update("UPDATE bookings SET status='CANCELLED' WHERE id=?",bid);Map<String,Object>bk=row("SELECT event_id,ticket_quantity FROM bookings WHERE id=?",bid);db.update("UPDATE events SET seats_available=MIN(total_seats,seats_available+?) WHERE id=?",bk.get("ticket_quantity"),bk.get("event_id"));}else db.update("UPDATE bookings SET status='CONFIRMED' WHERE id=?",bid);notify(user,"Cancellation "+decision.toLowerCase(),"Your cancellation request was "+decision.toLowerCase()+". Refunds are not processed by this application.","CANCELLATION");return row("SELECT * FROM cancellation_requests WHERE id=?",id);}
 @GetMapping("/admin/events") List<Map<String,Object>> adminEvents(HttpSession s){admin(s);return rows("SELECT * FROM events ORDER BY event_date,event_time");}
 @PatchMapping("/admin/events/{id}/seats") Map<String,Object> updateSeats(@PathVariable long id,@RequestBody Map<String,Object>b,HttpSession s){admin(s);int available=(int)num(b,"seatsAvailable");Map<String,Object> old=row("SELECT * FROM events WHERE id=?",id);if(old==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Event not found.");int sold=((Number)old.get("total_seats")).intValue()-((Number)old.get("seats_available")).intValue();if(available<0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Available seats cannot be negative.");db.update("UPDATE events SET seats_available=?,total_seats=? WHERE id=?",available,Math.max(1,sold+available),id);return event(id);}
 @PostMapping("/admin/events") Map<String,Object> addEvent(@RequestBody Map<String,Object>b,HttpSession s){admin(s);validateEvent(b);db.update("INSERT INTO events(title,category,city,venue,event_date,event_time,price,seats_available,total_seats,image,description) VALUES(?,?,?,?,?,?,?,?,?,?,?)",str(b,"title"),str(b,"category"),str(b,"city"),str(b,"venue"),str(b,"eventDate"),str(b,"eventTime"),dbl(b,"price"),num(b,"totalSeats"),num(b,"totalSeats"),str(b,"image"),str(b,"description"));return row("SELECT * FROM events WHERE title=? ORDER BY id DESC LIMIT 1",str(b,"title"));}
 @PutMapping("/admin/events/{id}") Map<String,Object> editEvent(@PathVariable long id,@RequestBody Map<String,Object>b,HttpSession s){admin(s);validateEvent(b);Map<String,Object>old=row("SELECT * FROM events WHERE id=?",id);if(old==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Event not found.");int sold=((Number)old.get("total_seats")).intValue()-((Number)old.get("seats_available")).intValue();int total=(int)num(b,"totalSeats");if(total<sold)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Total seats cannot be lower than tickets already sold.");db.update("UPDATE events SET title=?,category=?,city=?,venue=?,event_date=?,event_time=?,price=?,total_seats=?,seats_available=?,image=?,description=? WHERE id=?",str(b,"title"),str(b,"category"),str(b,"city"),str(b,"venue"),str(b,"eventDate"),str(b,"eventTime"),dbl(b,"price"),total,total-sold,str(b,"image"),str(b,"description"),id);return event(id);}
 @DeleteMapping("/admin/events/{id}") Map<String,String> deleteEvent(@PathVariable long id,HttpSession s){admin(s);if(row("SELECT id FROM events WHERE id=?",id)==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Event not found.");if(row("SELECT id FROM bookings WHERE event_id=?",id)!=null)throw new ResponseStatusException(HttpStatus.CONFLICT,"Events with booking history cannot be deleted. Edit or archive them instead.");db.update("DELETE FROM events WHERE id=?",id);return Map.of("message","Event deleted.");}
 private void validateEvent(Map<String,Object>b){for(String k:List.of("title","category","city","venue","eventDate","eventTime"))if(str(b,k).isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Missing field: "+k);if(dbl(b,"price")<0||num(b,"totalSeats")<1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Price and seat count are invalid.");try{LocalDate.parse(str(b,"eventDate"));}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Event date must use YYYY-MM-DD.");}}
 @PostMapping("/admin/bootstrap") Map<String,String> bootstrap(@RequestBody Map<String,Object>b){if(((Number)row("SELECT COUNT(*) n FROM users WHERE role='ADMIN'").get("n")).longValue()>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"An admin account already exists.");String name=str(b,"name"),email=str(b,"email").toLowerCase(Locale.ROOT),pass=str(b,"password");if(name.isBlank()||!email.contains("@")||pass.length()<12)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Provide name, valid email and admin password of at least 12 characters.");db.update("INSERT INTO users(name,email,password,role) VALUES(?,?,?,'ADMIN')",name,email,encoder.encode(pass));return Map.of("message","First admin account created. Log in normally.");}

 private List<Double> splitViaC(double total,int count){
  try {
   Path source=Paths.get("..","c-module","split.c").toAbsolutePath().normalize();
   if(!Files.exists(source)) throw new IOException("C source file not found at "+source);
   boolean windows=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
   Path executable=source.resolveSibling(windows?"split.exe":"split");
   Process compile=new ProcessBuilder("gcc",source.toString(),"-o",executable.toString(),"-lm").redirectErrorStream(true).start();
   String compileOutput=new String(compile.getInputStream().readAllBytes());
   if(compile.waitFor()!=0) throw new IOException("GCC compilation failed: "+compileOutput);
   Process run=new ProcessBuilder(executable.toString(),String.format(Locale.ROOT,"%.2f",total),String.valueOf(count)).redirectErrorStream(true).start();
   String output=new String(run.getInputStream().readAllBytes());
   if(run.waitFor()!=0) throw new IOException("C split program failed: "+output);
   List<Double> result=new ArrayList<>();
   for(String line:output.split("\\R")){String[] parts=line.trim().split("\\s+");if(parts.length==2)result.add(Double.parseDouble(parts[1]));}
   long cents=0;for(double value:result)cents+=Math.round(value*100);
   if(result.size()!=count||cents!=Math.round(total*100))throw new IOException("C module returned an invalid split total.");
   return result;
  }catch(Exception e){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"C split-bill module could not run. Verify GCC is installed and the c-module folder is present. Details: "+e.getMessage());}
 }
 private String str(Map<String,Object>b,String k){Object v=b.get(k);return v==null?"":String.valueOf(v);}
 private long num(Map<String,Object>b,String k){try{return Long.parseLong(str(b,k));}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid number: "+k);}}
 private double dbl(Map<String,Object>b,String k){try{return Double.parseDouble(str(b,k));}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid number: "+k);}}
}
