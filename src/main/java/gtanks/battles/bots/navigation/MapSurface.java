package gtanks.battles.bots.navigation;

import gtanks.battles.maps.Map;
import gtanks.utils.ResourceUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Высота поверхности карты по collision-геометрии:
 * collision-plane (горизонтальные плиты), collision-box (верх боксов),
 * collision-triangle (рампы). Используется для ботов, чтобы они стояли на грунте.
 */
@SuppressWarnings("unchecked")
public final class MapSurface {

    private static final float CELL = 125.0f;
    private static final float TOLERANCE = 120.0f;
    private static final HashMap<String, MapSurface> CACHE = new HashMap<>();

    private final float minX;
    private final float minY;
    private final int width;
    private final int height;
    private final ArrayList<Surface>[][] cells;

    private MapSurface(float minX, float minY, float maxX, float maxY, ArrayList<Surface> surfaces) {
        this.minX = minX;
        this.minY = minY;
        this.width = Math.max(1, (int) Math.ceil((maxX - minX) / CELL));
        this.height = Math.max(1, (int) Math.ceil((maxY - minY) / CELL));
        this.cells = new ArrayList[this.width][this.height];

        for (Surface surface : surfaces) {
            int fromX = Math.max(0, cellX(surface.minX));
            int toX = Math.min(this.width - 1, cellX(surface.maxX));
            int fromY = Math.max(0, cellY(surface.minY));
            int toY = Math.min(this.height - 1, cellY(surface.maxY));
            for (int x = fromX; x <= toX; ++x) {
                for (int y = fromY; y <= toY; ++y) {
                    if (this.cells[x][y] == null) {
                        this.cells[x][y] = new ArrayList<>();
                    }
                    this.cells[x][y].add(surface);
                }
            }
        }
    }

    public static MapSurface get(Map map) {
        return CACHE.computeIfAbsent(map.id, id -> build(map));
    }

    /**
     * Высота поверхности в точке. nearZ — текущая высота бота, чтобы не выбрать
     * платформу уровнем выше (мосты и т.п.). Возвращает NaN, если поверхности нет.
     */
    public float surfaceZ(float x, float y, float nearZ) {
        float best = Float.NaN;
        for (Surface surface : surfacesAt(x, y)) {
            float z = surface.heightAt(x, y);
            if (Float.isNaN(z) || z > nearZ + TOLERANCE) {
                continue;
            }
            if (Float.isNaN(best) || z > best) {
                best = z;
            }
        }
        return best;
    }

    /**
     * Поверхность, ближайшая по высоте к referenceZ (для выбора уровня спавна).
     * Возвращает NaN, если поверхностей нет.
     */
    public float closestZ(float x, float y, float referenceZ) {
        float best = Float.NaN;
        float bestDiff = Float.POSITIVE_INFINITY;
        for (Surface surface : surfacesAt(x, y)) {
            float z = surface.heightAt(x, y);
            if (Float.isNaN(z)) {
                continue;
            }
            float diff = Math.abs(z - referenceZ);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = z;
            }
        }
        return best;
    }

    private ArrayList<Surface> surfacesAt(float x, float y) {
        int cx = cellX(x);
        int cy = cellY(y);
        if (cx < 0 || cy < 0 || cx >= this.width || cy >= this.height) {
            return null;
        }
        return this.cells[cx][cy];
    }

    private int cellX(float x) {
        return (int) Math.floor((x - this.minX) / CELL);
    }

    private int cellY(float y) {
        return (int) Math.floor((y - this.minY) / CELL);
    }

    private static MapSurface build(Map map) {
        ArrayList<Surface> surfaces = new ArrayList<>();
        try {
            String fileName = map.id.endsWith(".xml") ? map.id : map.id + ".xml";
            File file = new File(ResourceUtils.data("maps/" + fileName));
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file);
            NodeList geometry = document.getElementsByTagName("collision-geometry");
            if (geometry.getLength() > 0) {
                Element geometryElement = (Element) geometry.item(0);
                loadPlanes(geometryElement, surfaces);
                loadBoxes(geometryElement, surfaces);
                loadTriangles(geometryElement, surfaces);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (surfaces.isEmpty()) {
            return new MapSurface(0.0f, 0.0f, 10000.0f, 10000.0f, surfaces);
        }

        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (Surface surface : surfaces) {
            minX = Math.min(minX, surface.minX);
            minY = Math.min(minY, surface.minY);
            maxX = Math.max(maxX, surface.maxX);
            maxY = Math.max(maxY, surface.maxY);
        }
        return new MapSurface(minX, minY, maxX, maxY, surfaces);
    }

    private static void loadPlanes(Element geometry, ArrayList<Surface> surfaces) {
        NodeList list = geometry.getElementsByTagName("collision-plane");
        for (int i = 0; i < list.getLength(); ++i) {
            Element plane = (Element) list.item(i);
            float w = childFloat(plane, "width");
            float l = childFloat(plane, "length");
            float[] position = childVector(plane, "position");
            if (position == null || Float.isNaN(w) || Float.isNaN(l)) {
                continue;
            }
            float[] rotation = childVector(plane, "rotation");
            float rz = rotation == null ? 0.0f : rotation[2];
            FlatSurface surface = new FlatSurface(
                    position[0],
                    position[1],
                    w / 2.0f,
                    l / 2.0f,
                    (float) Math.cos(rz),
                    (float) Math.sin(rz),
                    position[2]
            );
            surface.updateBounds();
            surfaces.add(surface);
        }
    }

    private static void loadBoxes(Element geometry, ArrayList<Surface> surfaces) {
        NodeList list = geometry.getElementsByTagName("collision-box");
        for (int i = 0; i < list.getLength(); ++i) {
            Element box = (Element) list.item(i);
            float[] size = childVector(box, "size");
            float[] position = childVector(box, "position");
            if (size == null || position == null) {
                continue;
            }
            float[] rotation = childVector(box, "rotation");
            float rz = rotation == null ? 0.0f : rotation[2];
            FlatSurface surface = new FlatSurface(
                    position[0],
                    position[1],
                    size[0] / 2.0f,
                    size[1] / 2.0f,
                    (float) Math.cos(rz),
                    (float) Math.sin(rz),
                    position[2] + size[2] / 2.0f
            );
            surface.updateBounds();
            surfaces.add(surface);
        }
    }

    private static void loadTriangles(Element geometry, ArrayList<Surface> surfaces) {
        NodeList list = geometry.getElementsByTagName("collision-triangle");
        for (int i = 0; i < list.getLength(); ++i) {
            Element triangle = (Element) list.item(i);
            float[] v0 = childVector(triangle, "v0");
            float[] v1 = childVector(triangle, "v1");
            float[] v2 = childVector(triangle, "v2");
            float[] position = childVector(triangle, "position");
            float[] rotation = childVector(triangle, "rotation");
            if (v0 == null || v1 == null || v2 == null || position == null) {
                continue;
            }
            float rx = rotation == null ? 0.0f : rotation[0];
            float ry = rotation == null ? 0.0f : rotation[1];
            float rz = rotation == null ? 0.0f : rotation[2];
            float[] a = toWorld(v0, position, rx, ry, rz);
            float[] b = toWorld(v1, position, rx, ry, rz);
            float[] c = toWorld(v2, position, rx, ry, rz);
            TriSurface surface = new TriSurface(a, b, c);
            surface.updateBounds();
            surfaces.add(surface);
        }
    }

    /**
     * world = position + Rz * Ry * Rx * local (как Matrix3D.recompose во Flash).
     */
    private static float[] toWorld(float[] local, float[] position, float rx, float ry, float rz) {
        float cosX = (float) Math.cos(rx);
        float sinX = (float) Math.sin(rx);
        float cosY = (float) Math.cos(ry);
        float sinY = (float) Math.sin(ry);
        float cosZ = (float) Math.cos(rz);
        float sinZ = (float) Math.sin(rz);

        float x1 = local[0];
        float y1 = local[1] * cosX - local[2] * sinX;
        float z1 = local[1] * sinX + local[2] * cosX;

        float x2 = x1 * cosY + z1 * sinY;
        float y2 = y1;
        float z2 = -x1 * sinY + z1 * cosY;

        float x3 = x2 * cosZ - y2 * sinZ;
        float y3 = x2 * sinZ + y2 * cosZ;

        return new float[]{position[0] + x3, position[1] + y3, position[2] + z2};
    }

    private static float childFloat(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return Float.NaN;
        }
        try {
            return Float.parseFloat(list.item(0).getTextContent().trim());
        } catch (Exception e) {
            return Float.NaN;
        }
    }

    private static float[] childVector(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        Element element = (Element) list.item(0);
        return new float[]{
                childFloat(element, "x"),
                childFloat(element, "y"),
                childFloat(element, "z")
        };
    }

    private abstract static class Surface {
        protected float minX;
        protected float maxX;
        protected float minY;
        protected float maxY;

        protected abstract void updateBounds();

        protected abstract float heightAt(float x, float y);
    }

    /**
     * Горизонтальный прямоугольник (плита или верх бокса), повёрнутый вокруг Z.
     */
    private static final class FlatSurface extends Surface {
        private final float cx;
        private final float cy;
        private final float hx;
        private final float hy;
        private final float cos;
        private final float sin;
        private final float z;

        private FlatSurface(float cx, float cy, float hx, float hy, float cos, float sin, float z) {
            this.cx = cx;
            this.cy = cy;
            this.hx = hx;
            this.hy = hy;
            this.cos = cos;
            this.sin = sin;
            this.z = z;
        }

        @Override
        protected void updateBounds() {
            float dx = this.hx * this.cos;
            float dy = this.hx * this.sin;
            float ex = this.hy * this.sin;
            float ey = this.hy * this.cos;
            this.minX = this.cx - Math.abs(dx) - Math.abs(ex);
            this.maxX = this.cx + Math.abs(dx) + Math.abs(ex);
            this.minY = this.cy - Math.abs(dy) - Math.abs(ey);
            this.maxY = this.cy + Math.abs(dy) + Math.abs(ey);
        }

        @Override
        protected float heightAt(float x, float y) {
            float dx = x - this.cx;
            float dy = y - this.cy;
            float lx = dx * this.cos + dy * this.sin;
            float ly = -dx * this.sin + dy * this.cos;
            if (Math.abs(lx) <= this.hx && Math.abs(ly) <= this.hy) {
                return this.z;
            }
            return Float.NaN;
        }
    }

    /**
     * Треугольник (рампа) в мировых координатах.
     */
    private static final class TriSurface extends Surface {
        private final float ax;
        private final float ay;
        private final float az;
        private final float bx;
        private final float by;
        private final float bz;
        private final float cx;
        private final float cy;
        private final float cz;

        private TriSurface(float[] a, float[] b, float[] c) {
            this.ax = a[0];
            this.ay = a[1];
            this.az = a[2];
            this.bx = b[0];
            this.by = b[1];
            this.bz = b[2];
            this.cx = c[0];
            this.cy = c[1];
            this.cz = c[2];
        }

        @Override
        protected void updateBounds() {
            this.minX = Math.min(this.ax, Math.min(this.bx, this.cx));
            this.maxX = Math.max(this.ax, Math.max(this.bx, this.cx));
            this.minY = Math.min(this.ay, Math.min(this.by, this.cy));
            this.maxY = Math.max(this.ay, Math.max(this.by, this.cy));
        }

        @Override
        protected float heightAt(float x, float y) {
            float den = (this.by - this.cy) * (this.ax - this.cx) + (this.cx - this.bx) * (this.ay - this.cy);
            if (Math.abs(den) < 1.0e-6f) {
                return Float.NaN;
            }
            float w1 = ((this.by - this.cy) * (x - this.cx) + (this.cx - this.bx) * (y - this.cy)) / den;
            float w2 = ((this.cy - this.ay) * (x - this.cx) + (this.ax - this.cx) * (y - this.cy)) / den;
            float w3 = 1.0f - w1 - w2;
            if (w1 < -0.02f || w2 < -0.02f || w3 < -0.02f) {
                return Float.NaN;
            }
            return w1 * this.az + w2 * this.bz + w3 * this.cz;
        }
    }
}
