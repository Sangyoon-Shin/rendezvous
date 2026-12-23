package com.example.meetpoint.recommendation;

import com.example.meetpoint.area.*;
import com.example.meetpoint.common.kakao.*;
import com.example.meetpoint.purpose.Subpurpose;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest;
import com.example.meetpoint.recommendation.dto.PrototypeRecommendationRequest.Participant;
import com.example.meetpoint.transit.client.*;
import java.nio.file.*;
import java.time.Clock;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.ObjectMapper;

/** Run from repository root. Live external calls require explicit --live-pair. */
public class Compare {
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
        boolean live = Arrays.asList(args).contains("--live-pair");
        TransitRouteClient client = null;
        if (live) {
            var props = new KakaoProperties(env.getProperty("KAKAO_REST_API_KEY"),"https://dapi.kakao.com",6000,
                Integer.parseInt(env.getProperty("KAKAO_ROUTE_DAILY_FREE")),0,1.0,
                Integer.parseInt(env.getProperty("KAKAO_ROUTE_DAILY_CAP")),0);
            var quota = new KakaoQuota(new JdbcTemplate(ds),props,Clock.systemUTC());
            if (quota.usage(KakaoQuota.Api.ROUTE).remaining()<100) throw new IllegalStateException("Insufficient daily quota");
            client = new KakaoTransitRouteClient(new KakaoHttp(props,new ObjectMapper(),quota));
        }
        var pool = new ArrayList<>(data.areas().keySet());
        Collections.sort(pool);
        var rng = new Random(20261223);
        var service = new PrototypeRecommendationService(null,null,Fixtures.places(),settings(5));
        System.out.println("group,origins,method,calls,warnings,top,mean_min,max_min,spread_min,fit,within");
        for (int g=0; g<=(live?0:300); g++) {
            if (g>0) Collections.shuffle(pool,rng);
            var ids = g==0 ? List.of("G0518","G0017","G0625","G0525") : pool.subList(0,4);
            var people = new ArrayList<Participant>();
            for(String id:ids) people.add(new Participant("p"+people.size(),id,90,null,null));
            var request = new PrototypeRecommendationRequest(Subpurpose.DINING_MEAL,people);
            for (String method:List.of("geo","rdv")) {
                System.setProperty("bench.geo",Boolean.toString(method.equals("geo")));
                var r = service.recommend(request,data,client);
                var cards = r.balancedRecommendations();
                String result = ",,,,,false";
                if(cards!=null && !cards.isEmpty()){
                    var card=cards.getFirst();
                    var t=card.participants().stream().mapToInt(p->p.durationMinutes()).summaryStatistics();
                    if(t.getCount()!=4) throw new IllegalStateException();
                    result=String.join(",",card.candidateAreaId(),""+t.getAverage(),""+t.getMax(),
                        ""+(t.getMax()-t.getMin()),""+card.scores().activity(),""+card.travel().allWithinLimits());
                }
                System.out.println(g+","+String.join("/",ids)+","+method+","+r.usage().routeCalls()+","+r.warnings().size()+","+result);
            }
        }
    }
}
