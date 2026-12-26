package gtanks.battles.bots.navigation;

import gtanks.battles.bonuses.BonusRegion;
import gtanks.battles.maps.Map;
import gtanks.battles.tanks.math.Vector3;
import gtanks.utils.ResourceUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Простая 2D-сетка проходимости по collision-box карты + A*.
 */
public final class MapNavigationGrid {

    private static final float CELL_SIZE = 250.0f;
    private static final float BOT_RADIUS = 55.0f;
    private static final HashMap<String, MapNavigationGrid> CACHE = new HashMap<>();

    private final float minX;
    private final float minY;
    private final int width;
    private final int height;
    private final boolean[][] blocked;
    private final List<Obstacle> obstacles;

    private MapNavigationGrid(float minX, float minY, float maxX, float maxY, List<Obstacle> obstacles) {
        this.minX = minX;
        this.minY = minY;
        this.width = Math.max(1, (int) Math.ceil((maxX - minX) / CELL_SIZE));
        this.height = Math.max(1, (int) Math.ceil((maxY - minY) / CELL_SIZE));
        this.blocked = new boolean[this.width][this.height];
        this.obstacles = obstacles;

        for (Obstacle obstacle : obstacles) {
            float halfW = obstacle.sizeX / 2.0f + BOT_RADIUS;
            float halfH = obstacle.sizeY / 2.0f + BOT_RADIUS;
            float cos = (float) Math.cos(obstacle.rotation);
            float sin = (float) Math.sin(obstacle.rotation);

            int fromX = Math.max(0, (int) ((obstacle.x - halfW - halfH - minX) / CELL_SIZE) - 1);
            int toX = Math.min(this.width - 1, (int) ((obstacle.x + halfW + halfH - minX) / CELL_SIZE) + 1);
            int fromY = Math.max(0, (int) ((obstacle.y - halfW - halfH - minY) / CELL_SIZE) - 1);
            int toY = Math.min(this.height - 1, (int) ((obstacle.y + halfW + halfH - minY) / CELL_SIZE) + 1);

            for (int x = fromX; x <= toX; ++x) {
                for (int y = fromY; y <= toY; ++y) {
                    float cx = minX + (x + 0.5f) * CELL_SIZE;
                    float cy = minY + (y + 0.5f) * CELL_SIZE;
                    float dx = cx - obstacle.x;
                    float dy = cy - obstacle.y;
                    float localX = dx * cos + dy * sin;
                    float localY = -dx * sin + dy * cos;
                    if (Math.abs(localX) <= halfW && Math.abs(localY) <= halfH) {
                        this.blocked[x][y] = true;
                    }
                }
            }
        }
    }

    public static MapNavigationGrid get(Map map) {
        return CACHE.computeIfAbsent(map.id, id -> build(map));
    }

    public boolean isBlockedAt(float x, float y) {
        int cx = clampX(toX(x));
        int cy = clampY(toY(y));
        return this.blocked[cx][cy];
    }

    /**
     * Точная проверка точки на пересечение с препятствием (без расширения по радиусу).
     * Используется для движения: спавн-точки рядом со стенами не должны замораживать бота.
     */
    public boolean isBlockedExact(float x, float y, float margin) {
        for (Obstacle obstacle : this.obstacles) {
            float halfW = obstacle.sizeX / 2.0f + margin;
            float halfH = obstacle.sizeY / 2.0f + margin;
            float dx = x - obstacle.x;
            float dy = y - obstacle.y;
            float localX = dx * obstacle.cos + dy * obstacle.sin;
            float localY = -dx * obstacle.sin + dy * obstacle.cos;
            if (Math.abs(localX) <= halfW && Math.abs(localY) <= halfH) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ближайшая свободная точка (центр клетки) для "спасения" застрявшего бота.
     * Возвращает null, если свободных клеток нет.
     */
    public float[] nearestFreePoint(float x, float y) {
        int sx = clampX(toX(x));
        int sy = clampY(toY(y));
        if (!this.blocked[sx][sy]) {
            return new float[]{x, y};
        }
        int[] free = nearestFree(sx, sy);
        if (free == null) {
            return null;
        }
        return new float[]{
                this.minX + (free[0] + 0.5f) * CELL_SIZE,
                this.minY + (free[1] + 0.5f) * CELL_SIZE
        };
    }

    public List<Vector3> findPath(Vector3 start, Vector3 goal) {
        int sx = clampX(toX(start.x));
        int sy = clampY(toY(start.y));
        int gx = clampX(toX(goal.x));
        int gy = clampY(toY(goal.y));

        if (this.blocked[sx][sy]) {
            int[] free = nearestFree(sx, sy);
            if (free == null) {
                return Collections.singletonList(goal);
            }
            sx = free[0];
            sy = free[1];
        }
        if (this.blocked[gx][gy]) {
            int[] free = nearestFree(gx, gy);
            if (free == null) {
                return Collections.singletonList(goal);
            }
            gx = free[0];
            gy = free[1];
        }
        if (sx == gx && sy == gy) {
            return Collections.singletonList(goal);
        }

        int n = this.width * this.height;
        float[] g = new float[n];
        int[] came = new int[n];
        boolean[] closed = new boolean[n];
        for (int i = 0; i < n; ++i) {
            g[i] = Float.POSITIVE_INFINITY;
            came[i] = -1;
        }

        int startIndex = sy * this.width + sx;
        int goalIndex = gy * this.width + gx;
        g[startIndex] = 0.0f;

        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(node -> node.f));
        open.add(new Node(startIndex, heuristic(sx, sy, gx, gy)));

        int[] dx = {1, -1, 0, 0, 1, 1, -1, -1};
        int[] dy = {0, 0, 1, -1, 1, -1, 1, -1};

        while (!open.isEmpty()) {
            Node current = open.poll();
            if (closed[current.index]) {
                continue;
            }
            closed[current.index] = true;
            if (current.index == goalIndex) {
                return buildPath(came, current.index, goal);
            }

            int cx = current.index % this.width;
            int cy = current.index / this.width;
            for (int i = 0; i < 8; ++i) {
                int nx = cx + dx[i];
                int ny = cy + dy[i];
                if (nx < 0 || ny < 0 || nx >= this.width || ny >= this.height || this.blocked[nx][ny]) {
                    continue;
                }
                int ni = ny * this.width + nx;
                float step = (i < 4) ? 1.0f : 1.41421356f;
                float tentative = g[current.index] + step;
                if (tentative >= g[ni]) {
                    continue;
                }
                came[ni] = current.index;
                g[ni] = tentative;
                open.add(new Node(ni, tentative + heuristic(nx, ny, gx, gy)));
            }
        }

        return Collections.singletonList(goal);
    }

    private List<Vector3> buildPath(int[] came, int goalIndex, Vector3 goal) {
        List<Vector3> path = new ArrayList<>();
        int current = goalIndex;
        while (current >= 0) {
            int x = current % this.width;
            int y = current / this.width;
            path.add(new Vector3(minX + (x + 0.5f) * CELL_SIZE, minY + (y + 0.5f) * CELL_SIZE, goal.z));
            current = came[current];
        }
        Collections.reverse(path);
        if (!path.isEmpty()) {
            path.set(path.size() - 1, goal);
        }
        return path;
    }

    private int[] nearestFree(int x, int y) {
        for (int radius = 1; radius < 12; ++radius) {
            for (int ox = -radius; ox <= radius; ++ox) {
                for (int oy = -radius; oy <= radius; ++oy) {
                    int nx = x + ox;
                    int ny = y + oy;
                    if (nx >= 0 && ny >= 0 && nx < this.width && ny < this.height && !this.blocked[nx][ny]) {
                        return new int[]{nx, ny};
                    }
                }
            }
        }
        return null;
    }

    private float heuristic(int x1, int y1, int x2, int y2) {
        int dx = Math.abs(x1 - x2);
        int dy = Math.abs(y1 - y2);
        return (float) (dx + dy) + (1.41421356f - 2.0f) * Math.min(dx, dy);
    }

    private int toX(float x) {
        return (int) Math.floor((x - this.minX) / CELL_SIZE);
    }

    private int toY(float y) {
        return (int) Math.floor((y - this.minY) / CELL_SIZE);
    }

    private int clampX(int x) {
        return Math.max(0, Math.min(this.width - 1, x));
    }

    private int clampY(int y) {
        return Math.max(0, Math.min(this.height - 1, y));
    }

    private static MapNavigationGrid build(Map map) {
        List<Obstacle> obstacles = loadObstacles(map);
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;

        List<Vector3> points = new ArrayList<>();
        points.addAll(map.spawnPositonsDM);
        points.addAll(map.spawnPositonsRed);
        points.addAll(map.spawnPositonsBlue);
        addCenters(points, map.goldsRegions);
        addCenters(points, map.crystallsRegions);
        addCenters(points, map.armorsRegions);
        addCenters(points, map.damagesRegions);
        addCenters(points, map.healthsRegions);
        addCenters(points, map.nitrosRegions);

        for (Vector3 point : points) {
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
        }
        for (Obstacle obstacle : obstacles) {
            minX = Math.min(minX, obstacle.x);
            minY = Math.min(minY, obstacle.y);
            maxX = Math.max(maxX, obstacle.x);
            maxY = Math.max(maxY, obstacle.y);
        }
        if (!Float.isFinite(minX)) {
            minX = 0.0f;
            minY = 0.0f;
            maxX = 10000.0f;
            maxY = 10000.0f;
        }
        minX -= 1000.0f;
        minY -= 1000.0f;
        maxX += 1000.0f;
        maxY += 1000.0f;
        return new MapNavigationGrid(minX, minY, maxX, maxY, obstacles);
    }

    private static void addCenters(List<Vector3> points, List<BonusRegion> regions) {
        for (BonusRegion region : regions) {
            points.add(new Vector3((region.min.x + region.max.x) / 2.0f, (region.min.y + region.max.y) / 2.0f, region.max.z));
        }
    }

    private static List<Obstacle> loadObstacles(Map map) {
        List<Obstacle> result = new ArrayList<>();
        try {
            String fileName = map.id.endsWith(".xml") ? map.id : map.id + ".xml";
            File file = new File(ResourceUtils.data("maps/" + fileName));
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file);
            NodeList boxes = document.getElementsByTagName("collision-box");
            for (int i = 0; i < boxes.getLength(); ++i) {
                Element box = (Element) boxes.item(i);
                Vector3 size = vector(box, "size");
                Vector3 position = vector(box, "position");
                Vector3 rotation = vector(box, "rotation");
                if (size == null || position == null) {
                    continue;
                }
                result.add(new Obstacle(position.x, position.y, size.x, size.y, rotation == null ? 0.0f : rotation.z));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }

    private static Vector3 vector(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        Element element = (Element) list.item(0);
        return new Vector3(
                floatValue(element, "x"),
                floatValue(element, "y"),
                floatValue(element, "z")
        );
    }

    private static float floatValue(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return 0.0f;
        }
        try {
            return Float.parseFloat(list.item(0).getTextContent().trim());
        } catch (Exception e) {
            return 0.0f;
        }
    }

    private static final class Obstacle {
        private final float x;
        private final float y;
        private final float sizeX;
        private final float sizeY;
        private final float rotation;
        private final float cos;
        private final float sin;

        private Obstacle(float x, float y, float sizeX, float sizeY, float rotation) {
            this.x = x;
            this.y = y;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.rotation = rotation;
            this.cos = (float) Math.cos(rotation);
            this.sin = (float) Math.sin(rotation);
        }
    }

    private static final class Node {
        private final int index;
        private final float f;

        private Node(int index, float f) {
            this.index = index;
            this.f = f;
        }
    }
}
