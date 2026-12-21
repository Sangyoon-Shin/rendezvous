-- V21 이후 균형 후보가 있는 모임 추천별 집계. 다른 보기에서도 같은 역을 선택할 수 있다.
-- 투표·확정된 역의 포함 여부만 측정하며, 펼침 여부나 만족도는 알 수 없다.
WITH choices AS (
    SELECT r.id, max(c.balanced_rank) AS candidates,
           bool_or(v.participant_id IS NOT NULL) AS voted,
           bool_or(v.participant_id IS NOT NULL AND c.balanced_rank <= 3) AS top3_vote,
           bool_or(v.participant_id IS NOT NULL AND c.balanced_rank <= 5) AS top5_vote,
           max(c.balanced_rank) FILTER (WHERE m.confirmed_recommendation_id = r.id
                  AND m.confirmed_station_group_id = c.station_group_id) AS confirmed_rank
    FROM recommendation r
    JOIN meeting m ON m.id = r.meeting_id
    JOIN recommendation_candidate c ON c.recommendation_id = r.id
    LEFT JOIN meeting_vote v ON v.recommendation_id = r.id AND v.station_group_id = c.station_group_id
    WHERE r.scoring_version = 's7' AND r.status IN ('DONE', 'PARTIAL')
    GROUP BY r.id
)
SELECT candidates, count(*) AS jobs,
       count(*) FILTER (WHERE voted) AS voted_jobs,
       count(*) FILTER (WHERE top3_vote) AS voted_top3,
       count(*) FILTER (WHERE top5_vote) AS voted_top5,
       count(*) FILTER (WHERE confirmed_rank <= 3) AS confirmed_top3,
       count(*) FILTER (WHERE confirmed_rank IN (4, 5)) AS confirmed_extra
FROM choices WHERE candidates IS NOT NULL GROUP BY candidates ORDER BY candidates;
