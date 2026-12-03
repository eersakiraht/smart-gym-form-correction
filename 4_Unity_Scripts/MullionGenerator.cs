using UnityEngine;

/// <summary>
/// Adds frame bars (mullions + rails) to a glass wall automatically.
///
/// How to use:
///   1. Put this script on the glass wall object.
///   2. Drag your FrameMat into "Frame Material".
///   3. Right-click the component header (or click the 3 dots) -> "Generate Mullions".
///   4. Save the scene. You can remove this script afterwards - the bars stay.
///
/// Run it again any time to rebuild the bars with new settings.
/// Works for walls that run straight along the X or Z axis.
/// </summary>
public class MullionGenerator : MonoBehaviour
{
    public Material frameMaterial;

    [Tooltip("Distance between vertical bars (metres)")]
    public float spacing = 1.5f;

    [Tooltip("Bar thickness (metres)")]
    public float thickness = 0.06f;

    [Tooltip("Add a horizontal rail at this height (0 = no middle rail)")]
    public float middleRailHeight = 1.0f;

    [ContextMenu("Generate Mullions")]
    public void Generate()
    {
        Renderer rend = GetComponent<Renderer>();
        if (rend == null) { Debug.LogError("[Mullions] Put this on the glass wall (needs a Renderer)."); return; }

        // remove bars from an earlier run
        Transform old = transform.parent != null
            ? transform.parent.Find(name + "_Frames")
            : GameObject.Find(name + "_Frames")?.transform;
        if (old != null) DestroyImmediate(old.gameObject);

        Bounds b = rend.bounds;
        bool alongX = b.size.x >= b.size.z;              // which way the wall runs
        float length = alongX ? b.size.x : b.size.z;
        float start  = alongX ? b.min.x : b.min.z;
        float centre = alongX ? b.center.z : b.center.x; // the thin direction
        float halfThin = alongX ? b.extents.z : b.extents.x;

        // put the bars on the side facing the camera (inside the room)
        Camera cam = Camera.main;
        float camSide = cam != null ? (alongX ? cam.transform.position.z : cam.transform.position.x) : centre - 1f;
        float side = Mathf.Sign(camSide - centre);
        float face = centre + side * (halfThin + thickness * 0.5f + 0.01f);

        float bottom = b.min.y, top = b.max.y, height = top - bottom;

        GameObject parent = new GameObject(name + "_Frames");
        parent.transform.SetParent(transform.parent, true);

        // vertical bars
        int count = Mathf.Max(1, Mathf.RoundToInt(length / spacing));
        for (int i = 0; i <= count; i++)
        {
            float along = start + i * (length / count);
            Vector3 pos = alongX ? new Vector3(along, bottom + height / 2f, face)
                                 : new Vector3(face, bottom + height / 2f, along);
            Bar(parent.transform, "Mullion_" + i, pos, alongX ? new Vector3(thickness, height, thickness)
                                                              : new Vector3(thickness, height, thickness));
        }

        // horizontal rails
        float mid = start + length / 2f;
        Rail(parent.transform, "Rail_Top", alongX, mid, top - thickness / 2f, face, length);
        Rail(parent.transform, "Rail_Bottom", alongX, mid, bottom + thickness / 2f, face, length);
        if (middleRailHeight > 0f && middleRailHeight < height)
            Rail(parent.transform, "Rail_Middle", alongX, mid, bottom + middleRailHeight, face, length);

        Debug.Log($"[Mullions] Added {count + 1} vertical bars and rails to {name}.");
    }

    void Rail(Transform parent, string n, bool alongX, float mid, float y, float face, float length)
    {
        Vector3 pos = alongX ? new Vector3(mid, y, face) : new Vector3(face, y, mid);
        Vector3 scale = alongX ? new Vector3(length, thickness, thickness) : new Vector3(thickness, thickness, length);
        Bar(parent, n, pos, scale);
    }

    void Bar(Transform parent, string n, Vector3 pos, Vector3 scale)
    {
        GameObject bar = GameObject.CreatePrimitive(PrimitiveType.Cube);
        bar.name = n;
        DestroyImmediate(bar.GetComponent<Collider>());
        bar.transform.SetParent(parent, true);
        bar.transform.position = pos;
        bar.transform.rotation = Quaternion.identity;
        bar.transform.localScale = scale;
        if (frameMaterial != null) bar.GetComponent<Renderer>().sharedMaterial = frameMaterial;
    }
}
