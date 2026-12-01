-- I1. Phim dành cho khán giả từ 16 tuổi (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title, m.age_rating, m.duration_min
FROM movies m
WHERE m.age_rating IN ('T16', 'T18')
ORDER BY m.age_rating DESC, m.title ASC;
