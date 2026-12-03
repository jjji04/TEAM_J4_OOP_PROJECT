package com.cinema.app;

import com.cinema.movie.Movie;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * 영화 포스터 (D 담당, 웹 디자인).
 *
 * 1) data/posters/ 폴더에 이미지가 있으면 그걸 쓴다: "영화번호.jpg"(예: 1.jpg) 또는 "영화제목.png"(예: 인터스텔라.png)
 *    → 발표 때 실제 포스터를 넣고 싶으면 이 폴더에 파일만 넣으면 된다 (data/는 GitHub에 안 올라감)
 * 2) 없으면 장르별 디자인의 SVG 포스터를 그린다. 제목으로 무늬(별 위치 등)를 정해서 영화마다 다르게 보인다.
 */
final class Posters {
    private static final String[] EXTENSIONS = { "jpg", "jpeg", "png", "webp" };

    private Posters() { }

    /** 포스터 이미지 파일 (없으면 null) */
    static Path findImage(Path posterDir, Movie movie) {
        if (posterDir == null || movie == null) return null;
        for (String ext : EXTENSIONS) {
            for (String name : new String[] { String.valueOf(movie.getMovieId()), movie.getTitle() }) {
                Path p = posterDir.resolve(name + "." + ext);
                if (p.normalize().startsWith(posterDir.normalize()) && Files.isRegularFile(p)) return p;
            }
        }
        return null;
    }

    static String contentType(Path file) {
        String n = file.getFileName().toString().toLowerCase();
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".webp")) return "image/webp";
        return "image/jpeg";
    }

    static byte[] read(Path file) throws IOException {
        return Files.readAllBytes(file);
    }

    static byte[] svgBytes(Movie movie) {
        return svg(movie).getBytes(StandardCharsets.UTF_8);
    }

    /** 장르별 색·무늬로 그린 포스터 (300×450) */
    static String svg(Movie movie) {
        String title = movie.getTitle();
        String genre = movie.getGenre() == null ? "" : movie.getGenre();
        Random rnd = new Random(title.hashCode() * 31L + genre.hashCode());
        String[] c = palette(genre, rnd);
        StringBuilder s = new StringBuilder();
        s.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 300 450' preserveAspectRatio='xMidYMid slice'>")
         .append("<defs><linearGradient id='bg' x1='0' y1='0' x2='0.3' y2='1'><stop offset='0' stop-color='").append(c[0])
         .append("'/><stop offset='1' stop-color='").append(c[1]).append("'/></linearGradient>")
         .append("<radialGradient id='glow'><stop offset='0' stop-color='").append(c[2]).append("' stop-opacity='.9'/>")
         .append("<stop offset='1' stop-color='").append(c[2]).append("' stop-opacity='0'/></radialGradient>")
         .append("<linearGradient id='fade' x1='0' y1='0' x2='0' y2='1'><stop offset='.45' stop-color='#000' stop-opacity='0'/>")
         .append("<stop offset='1' stop-color='#000' stop-opacity='.85'/></linearGradient></defs>")
         .append("<rect width='300' height='450' fill='url(#bg)'/>");

        double gx = 60 + rnd.nextInt(180), gy = 90 + rnd.nextInt(120);
        s.append("<circle cx='").append(gx).append("' cy='").append(gy).append("' r='170' fill='url(#glow)' opacity='.55'/>");

        if (genre.contains("SF") || genre.contains("공상") || genre.contains("우주")) {
            stars(s, rnd, 70);
            double px = 70 + rnd.nextInt(160), py = 120 + rnd.nextInt(70), r = 46 + rnd.nextInt(26);
            s.append("<circle cx='").append(px).append("' cy='").append(py).append("' r='").append(r).append("' fill='").append(c[2])
             .append("' opacity='.9'/><circle cx='").append(px - r * .3).append("' cy='").append(py - r * .3).append("' r='").append(r)
             .append("' fill='#fff' opacity='.12'/><ellipse cx='").append(px).append("' cy='").append(py).append("' rx='").append(r * 1.9)
             .append("' ry='").append(r * .38).append("' fill='none' stroke='#fff' stroke-opacity='.55' stroke-width='3' transform='rotate(-18 ")
             .append(px).append(' ').append(py).append(")'/>");
        } else if (genre.contains("로맨스") || genre.contains("멜로") || genre.contains("뮤지컬")) {
            stars(s, rnd, 40);
            s.append("<circle cx='").append(gx).append("' cy='").append(gy).append("' r='38' fill='#fff4e0' opacity='.9'/>");
            skyline(s, rnd, "#120818");
        } else if (genre.contains("액션") || genre.contains("스릴러") || genre.contains("범죄")) {
            for (int i = 0; i < 9; i++) {
                int x = rnd.nextInt(360) - 30;
                s.append("<polygon points='").append(x).append(",0 ").append(x + 14).append(",0 ").append(x - 120).append(",450 ")
                 .append(x - 134).append(",450' fill='").append(c[2]).append("' opacity='").append(String.format(java.util.Locale.ROOT, "%.2f", .06 + rnd.nextDouble() * .18)).append("'/>");
            }
        } else {
            for (int i = 0; i < 5; i++) {
                int x = 40 + rnd.nextInt(220);
                s.append("<polygon points='").append(x).append(",0 ").append(x + 30).append(",0 ").append(x + 110).append(",450 ")
                 .append(x - 50).append(",450' fill='#fff' opacity='.05'/>");
            }
            stars(s, rnd, 25);
        }

        s.append("<rect width='300' height='450' fill='url(#fade)'/>")
         .append("<text x='150' y='40' text-anchor='middle' fill='#fff' fill-opacity='.7' font-size='10' letter-spacing='4' ")
         .append(FONT).append(">J4 CINEMA PRESENTS</text>");
        titleText(s, title);
        s.append("<text x='150' y='424' text-anchor='middle' fill='#fff' fill-opacity='.75' font-size='12' letter-spacing='2' ").append(FONT).append('>')
         .append(xml(genre.isEmpty() ? "MOVIE" : genre)).append(" · ").append(movie.getRunningTime()).append("분</text>")
         .append("<rect x='20' y='20' width='260' height='410' fill='none' stroke='#fff' stroke-opacity='.08'/>")
         .append("</svg>");
        return s.toString();
    }

    private static final String FONT = "font-family='Pretendard,Apple SD Gothic Neo,Malgun Gothic,sans-serif'";

    private static void titleText(StringBuilder s, String title) {
        String[] lines = title.length() > 7 && title.contains(" ")
                ? splitHalf(title)
                : title.length() > 9 ? new String[] { title.substring(0, (title.length() + 1) / 2), title.substring((title.length() + 1) / 2) }
                                     : new String[] { title };
        int longest = 1;
        for (String l : lines) longest = Math.max(longest, l.length());
        int size = (int) Math.min(58, 250.0 / longest);
        int y = 380 - (lines.length - 1) * (size + 6);
        for (String line : lines) {
            s.append("<text x='150' y='").append(y).append("' text-anchor='middle' fill='#fff' font-weight='900' font-size='").append(size)
             .append("' letter-spacing='-1' ").append(FONT).append(" style='paint-order:stroke' stroke='#000' stroke-opacity='.25' stroke-width='4'>")
             .append(xml(line)).append("</text>");
            y += size + 6;
        }
    }

    private static String[] splitHalf(String title) {
        int mid = title.length() / 2, best = -1;
        for (int i = 0; i < title.length(); i++) {
            if (title.charAt(i) == ' ' && (best < 0 || Math.abs(i - mid) < Math.abs(best - mid))) best = i;
        }
        return new String[] { title.substring(0, best).trim(), title.substring(best + 1).trim() };
    }

    private static void stars(StringBuilder s, Random rnd, int n) {
        for (int i = 0; i < n; i++) {
            s.append("<circle cx='").append(rnd.nextInt(300)).append("' cy='").append(rnd.nextInt(300)).append("' r='")
             .append(String.format(java.util.Locale.ROOT, "%.1f", .4 + rnd.nextDouble() * 1.3)).append("' fill='#fff' opacity='")
             .append(String.format(java.util.Locale.ROOT, "%.2f", .25 + rnd.nextDouble() * .7)).append("'/>");
        }
    }

    private static void skyline(StringBuilder s, Random rnd, String color) {
        int x = 0;
        while (x < 300) {
            int w = 18 + rnd.nextInt(30), h = 40 + rnd.nextInt(130);
            s.append("<rect x='").append(x).append("' y='").append(450 - 70 - h).append("' width='").append(w).append("' height='")
             .append(h + 70).append("' fill='").append(color).append("'/>");
            for (int k = 0; k < 4; k++) {
                if (rnd.nextBoolean()) {
                    s.append("<rect x='").append(x + 4 + rnd.nextInt(Math.max(1, w - 8))).append("' y='").append(450 - 70 - h + 8 + rnd.nextInt(Math.max(1, h - 10)))
                     .append("' width='3' height='4' fill='#ffd98a' opacity='.8'/>");
                }
            }
            x += w + 2;
        }
    }

    private static String[] palette(String genre, Random rnd) {
        if (genre.contains("SF") || genre.contains("우주")) return new String[] { "#070b24", "#2b1055", "#7aa2ff" };
        if (genre.contains("로맨스") || genre.contains("멜로") || genre.contains("뮤지컬")) return new String[] { "#1d0b33", "#7a2a6e", "#ff9ec4" };
        if (genre.contains("액션") || genre.contains("범죄")) return new String[] { "#120404", "#5c0f0f", "#ff6b35" };
        if (genre.contains("공포") || genre.contains("스릴러")) return new String[] { "#030303", "#1f0b0b", "#c1121f" };
        if (genre.contains("애니")) return new String[] { "#062a40", "#0f7c8c", "#ffd166" };
        if (genre.contains("드라마")) return new String[] { "#17120d", "#5a3a22", "#f2c078" };
        int hue = rnd.nextInt(360);
        return new String[] { "hsl(" + hue + ",45%,8%)", "hsl(" + ((hue + 40) % 360) + ",45%,26%)", "hsl(" + ((hue + 180) % 360) + ",80%,65%)" };
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;");
    }
}
