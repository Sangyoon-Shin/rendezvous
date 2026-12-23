package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.*;
import com.example.meetpoint.common.kakao.*;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.transit.client.*;
import com.example.meetpoint.transit.client.TransitRouteClient.RouteResult;
import java.nio.file.*;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.ObjectMapper;

/** Run from repository root. Live external calls require explicit --live. */
public class RecommendationBench {
    static RecommendationProperties settings(int concurrency) {
        return new RecommendationProperties("서울,경기,인천","kakao",40,50,concurrency);
    }

    public static void main(String[] args) throws Exception {
        var env = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("backend/.env"))) { env.load(reader); }
        String url = env.getProperty("DB_URL");
        if (!url.startsWith("jdbc:postgresql://localhost:")) throw new IllegalArgumentException("local DB only");
        var ds = new DriverManagerDataSource(url,env.getProperty("DB_USERNAME"),env.getProperty("DB_PASSWORD"));
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("db",ds);
        var data = new StationDataRepository(beans.getBeanProvider(DataSource.class),settings(5)).get();
        System.err.println(data.graph().version()+" "+data.all().size());
        List<StationArea> stations = new ArrayList<>();
        for(String name : List.of("인하대","강남","홍대입구","잠실(송파구청)","수원","부평","왕십리","일산","종로3가","서울")) {
            stations.add(data.all().stream().filter(a -> a.name().equals(name+"역") || a.name().equals(name))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(name)));
        }
        if(Arrays.asList(args).contains("--live") || Arrays.asList(args).contains("--live-four")) {
            var props = new KakaoProperties(env.getProperty("KAKAO_REST_API_KEY"),"https://dapi.kakao.com",6000,
                Integer.parseInt(env.getProperty("KAKAO_ROUTE_DAILY_FREE")),0,1.0,
                Integer.parseInt(env.getProperty("KAKAO_ROUTE_DAILY_CAP")),0);
            var quota = new KakaoQuota(new JdbcTemplate(ds),props,Clock.systemUTC());
            var client = new KakaoTransitRouteClient(new KakaoHttp(props,new ObjectMapper(),quota));
            if(Arrays.asList(args).contains("--live-four")) {
                var service=new PrototypeRecommendationService(null,null,Fixtures.places(),settings(5));
                List<Participant> people = new ArrayList<>();
                for(int i=0;i<4;i++) people.add(new Participant("p"+i,stations.get(i).id(),90,null,null));
                var request=new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,people);
                long start=System.nanoTime();
                var result=service.recommend(request,data,client);
                System.out.printf(Locale.ROOT,"elapsed_ms=%.2f calls=%d results=%d warnings=%d%n",
                    (System.nanoTime()-start)/1e6,result.usage().routeCalls(),result.recommendations().size(),result.warnings().size());
                return;
            }
            var errors=new IntSummaryStatistics();
            var times=new ArrayList<Double>();
            for(int i=0;i<10;i++) {
                var a=stations.get(i);
                var b=stations.get((i+3)%10);
                var route=GraphRoutes.route(data,Origins.resolve("test",a.lat(),a.lon(),data),b);
                long start=System.nanoTime();
                var result=client.route(a.lat(),a.lon(),b.destLat(),b.destLon());
                double elapsed=(System.nanoTime()-start)/1e6;
                if(!result.status().name().equals("OK")) break;
                times.add(elapsed);
                errors.accept(Math.abs(route.minutes()-result.minutes()));
                Thread.sleep(500);
            }
            Collections.sort(times);
            int n=times.size();
            if(n>0) System.out.printf(Locale.ROOT,"ok=%d mae=%.2f max=%d median_ms=%.2f%n",
                n,errors.getAverage(),errors.getMax(),(times.get((n-1)/2)+times.get(n/2))/2);
            return;
        }
        System.out.println("people,concurrency,run,elapsed_ms,calls,peak,results");
        for(int n : List.of(2,4,6,8)) {
            List<Participant> people = new ArrayList<>();
            for(int i=0;i<n;i++) people.add(new Participant("p"+i,stations.get(i).id(),90,null,null));
            var request=new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,people);
            for(int run=-3;run<=20;run++) {
                for(int c : run%2==0 ? List.of(0,1,5) : List.of(5,1,0)) {
                    if(c==1 && n!=4) continue;
                    var service=new PrototypeRecommendationService(null,null,Fixtures.places(),settings(Math.max(c,1)));
                    var active=new AtomicInteger();
                    var peak=new AtomicInteger();
                    TransitRouteClient mock=(x,y,z,w)->{
                        peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                        try { Thread.sleep(20); }
                        catch(InterruptedException e) { throw new IllegalStateException(e); }
                        finally { active.decrementAndGet(); }
                        return RouteResult.ok(30,1,5);
                    };
                    long start=System.nanoTime();
                    var result=service.recommend(request,data,c==0?null:mock);
                    double elapsed=(System.nanoTime()-start)/1e6;
                    if(run>0) System.out.printf(Locale.ROOT,"%d,%d,%d,%.3f,%d,%d,%d%n",n,c,run,elapsed,
                        result.usage().routeCalls(),peak.get(),result.recommendations().size());
                }
            }
        }
    }
}
