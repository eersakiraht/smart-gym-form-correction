using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using TMPro;
using UnityEngine;

/// <summary>
/// Makes a humanoid avatar do a proper parallel bodyweight / goblet squat from the
/// ESP32 thigh angle, and shows CORRECT / WRONG feedback for every rep.
///
/// Pose at the bottom of a parallel squat (thigh angle = 90):
///   Thigh      : horizontal, angled out 20 deg (knees track over the toes)
///   Knee       : about 115 deg of flexion
///   Shin       : about 25 deg forward of vertical
///   Ankle      : about 65 deg between shin and foot, heels flat
///   Feet       : a little wider than hips, toes turned out 20 deg, never slide
///   Torso      : flat back, leaning forward about 30 deg (hip angle about 60 deg)
///   Head/neck  : neutral, following the torso slightly downward
///   Arms       : straight out in front at shoulder height, parallel, palms down
///                (or clasped at the chest / hanging down - see Arm Style)
///
/// UDP port 6001 messages (from UnityBridge.java):
///   ANGLE|<thigh>|<back or -1>              e.g. ANGLE|72.4|-1.0
///   REP|<result>|<depth>|<total>|<correct>|<back or -1>|<reason>
///                                           e.g. REP|WRONG|86|5|4|58|LEAN
///   reason = OK, DEPTH (not deep enough), LEAN (back too far forward) or BOTH
///
/// Put this on the avatar (the object with the Animator, no Controller). Start in T-pose.
/// </summary>
public class AvatarController : MonoBehaviour
{
    [Header("Network")]
    public int listenPort = 6001;

    [Header("Legs and feet")]
    [Tooltip("Shin forward tilt = thigh angle x this (0.28 -> 25 deg at parallel)")]
    public float shinRatio = 0.28f;
    [Range(0, 35)] public float maxShinTilt = 30f;
    [Tooltip("Toes and knees turned out from straight ahead")]
    [Range(0, 35)] public float toeOutDeg = 20f;
    [Tooltip("How far each leg angles out from vertical (stance width)")]
    [Range(0, 15)] public float stanceSpreadDeg = 7f;

    [Header("Torso and head")]
    [Tooltip("Torso lean = thigh angle x this, used when there is no back sensor (0.33 -> 30 deg at parallel)")]
    public float autoLeanRatio = 0.33f;
    [Range(0, 60)] public float maxLean = 45f;
    [Tooltip("How much the head follows the torso lean (0 = looks straight ahead, 1 = in line with spine)")]
    [Range(0, 1)] public float headFollow = 0f;

    public enum ArmStyle { StraightForward, Clasped, Down }

    [Header("Arms and hands")]
    [Tooltip("StraightForward = arms out in front at shoulder height, palms down (bodyweight squat)\n" +
             "Clasped = hands together in front of the chest (goblet squat)\nDown = arms hang by the sides")]
    public ArmStyle armStyle = ArmStyle.StraightForward;
    [Tooltip("StraightForward only: tilt the arms up (+) or down (-) from level")]
    [Range(-20, 20)] public float armRaiseDeg = 0f;
    [Tooltip("How far in front of the chest the hands are (fraction of arm length)")]
    [Range(0.2f, 0.7f)] public float handsForward = 0.42f;
    [Tooltip("How far below the shoulders the hands are (fraction of arm length)")]
    [Range(0f, 0.5f)] public float handsDown = 0.22f;
    [Tooltip("Finger curl per joint, for cupped hands")]
    [Range(0, 80)] public float fingerCurl = 40f;

    [Header("Motion")]
    [Tooltip("Higher = snappier, lower = smoother")]
    public float smoothing = 12f;

    [Header("Feedback")]
    public Color correctColor = new Color(0.2f, 0.9f, 0.3f);
    public Color wrongColor = new Color(0.95f, 0.2f, 0.2f);
    public float flashSeconds = 0.8f;

    [Header("UI (optional - drag TextMeshPro texts here)")]
    public TMP_Text repsText;
    public TMP_Text accuracyText;
    public TMP_Text statusText;
    public TMP_Text angleText;
    [Tooltip("Optional: shows the live back lean from the back sensor")]
    public TMP_Text backText;

    [Header("Web build: live data from the Java server on this laptop")]
    public string webSocketUrl = "ws://localhost:6002";

    [Header("Testing without the ESP32 (web build uses it until the server answers)")]
    public bool useTestSlider = false;
    [Range(0, 110)] public float testThighAngle = 0;
    [Range(0, 70)]  public float testBackAngle = 0;
    [Tooltip("Draws on-screen sliders and squat buttons in test mode")]
    public bool showTestControls = true;
    [Tooltip("Same rules as the ESP32 sketch")]
    public float testGoodDepth = 80, testMaxLean = 45, testStartAngle = 40, testEndAngle = 25;

    // ---- network thread data ----
    UdpClient udp;
    Thread receiveThread;
    volatile bool running;
    float netThigh;
    float netBack = -1f;
    long lastPacketTicks;
    readonly ConcurrentQueue<string> repEvents = new ConcurrentQueue<string>();

    // ---- bones ----
    class Finger { public Transform a, b, c; public Vector3 cDirLocal; }

    Animator anim;
    Transform spine, head;
    Transform upLegL, upLegR, lowLegL, lowLegR, footL, footR;
    Transform upArmL, upArmR, lowArmL, lowArmR, handL, handR;
    readonly List<Transform> posedBones = new List<Transform>();
    readonly List<Quaternion> restLocal = new List<Quaternion>();
    readonly List<Finger> fingersL = new List<Finger>(), fingersR = new List<Finger>();
    Quaternion footLRel, footRRel, headRel;
    Vector3 palmLocalL, palmLocalR;
    float legSideL, legSideR;
    float upperArmLen, foreArmLen;
    Vector3 basePosition;
    Vector3 footAnchorLocal;

    // ---- state ----
    float thigh;
    float back;
    Renderer[] renderers;
    Color[][] originalColors;
    float flashUntil;

    // ---- test mode: judges reps locally with the ESP32 rules ----
    bool testInRep;
    float testMaxThigh, testMaxBack;
    int testTotal, testGood;
    Coroutine testRoutine;

    void Start()
    {
        anim = GetComponent<Animator>();
        spine   = Bone(HumanBodyBones.Spine);
        head    = Bone(HumanBodyBones.Head);
        upLegL  = Bone(HumanBodyBones.LeftUpperLeg);
        upLegR  = Bone(HumanBodyBones.RightUpperLeg);
        lowLegL = Bone(HumanBodyBones.LeftLowerLeg);
        lowLegR = Bone(HumanBodyBones.RightLowerLeg);
        footL   = Bone(HumanBodyBones.LeftFoot);
        footR   = Bone(HumanBodyBones.RightFoot);
        upArmL  = Bone(HumanBodyBones.LeftUpperArm);
        upArmR  = Bone(HumanBodyBones.RightUpperArm);
        lowArmL = Bone(HumanBodyBones.LeftLowerArm);
        lowArmR = Bone(HumanBodyBones.RightLowerArm);
        handL   = Bone(HumanBodyBones.LeftHand);
        handR   = Bone(HumanBodyBones.RightHand);

        AddFinger(fingersL, HumanBodyBones.LeftIndexProximal,  HumanBodyBones.LeftIndexIntermediate,  HumanBodyBones.LeftIndexDistal);
        AddFinger(fingersL, HumanBodyBones.LeftMiddleProximal, HumanBodyBones.LeftMiddleIntermediate, HumanBodyBones.LeftMiddleDistal);
        AddFinger(fingersL, HumanBodyBones.LeftRingProximal,   HumanBodyBones.LeftRingIntermediate,   HumanBodyBones.LeftRingDistal);
        AddFinger(fingersL, HumanBodyBones.LeftLittleProximal, HumanBodyBones.LeftLittleIntermediate, HumanBodyBones.LeftLittleDistal);
        AddFinger(fingersR, HumanBodyBones.RightIndexProximal,  HumanBodyBones.RightIndexIntermediate,  HumanBodyBones.RightIndexDistal);
        AddFinger(fingersR, HumanBodyBones.RightMiddleProximal, HumanBodyBones.RightMiddleIntermediate, HumanBodyBones.RightMiddleDistal);
        AddFinger(fingersR, HumanBodyBones.RightRingProximal,   HumanBodyBones.RightRingIntermediate,   HumanBodyBones.RightRingDistal);
        AddFinger(fingersR, HumanBodyBones.RightLittleProximal, HumanBodyBones.RightLittleIntermediate, HumanBodyBones.RightLittleDistal);

        foreach (Transform t in new[] { spine, head, upLegL, upLegR, lowLegL, lowLegR, footL, footR,
                                        upArmL, upArmR, lowArmL, lowArmR, handL, handR })
            Remember(t);

        Quaternion rootInv = Quaternion.Inverse(transform.rotation);
        footLRel = rootInv * footL.rotation;
        footRRel = rootInv * footR.rotation;
        headRel  = rootInv * head.rotation;

        // In T-pose the palms face down
        palmLocalL = Quaternion.Inverse(handL.rotation) * -transform.up;
        palmLocalR = Quaternion.Inverse(handR.rotation) * -transform.up;

        legSideL = Vector3.Dot((lowLegL.position - upLegL.position).normalized, transform.right);
        legSideR = Vector3.Dot((lowLegR.position - upLegR.position).normalized, transform.right);
        upperArmLen = Vector3.Distance(upArmL.position, lowArmL.position);
        foreArmLen  = Vector3.Distance(lowArmL.position, handL.position);

        basePosition = transform.position;
        footAnchorLocal = transform.InverseTransformPoint((footL.position + footR.position) * 0.5f);

        // remember original colours for the green/red flash
        renderers = GetComponentsInChildren<Renderer>();
        originalColors = new Color[renderers.Length][];
        for (int i = 0; i < renderers.Length; i++)
        {
            Material[] mats = renderers[i].materials;
            originalColors[i] = new Color[mats.Length];
            for (int m = 0; m < mats.Length; m++) originalColors[i][m] = GetColor(mats[m]);
        }

#if UNITY_WEBGL && !UNITY_EDITOR
        useTestSlider = true;          // sliders until the Java server answers on the WebSocket
        SmartGymConnect(webSocketUrl, gameObject.name);
#else
        StartListening();
#endif
        SetText(statusText, useTestSlider ? "Test mode" : "Waiting for data...");
        SetText(repsText, "Reps: 0");
        SetText(accuracyText, "Accuracy: --");
    }

    Transform Bone(HumanBodyBones b) => anim.GetBoneTransform(b);

    void Remember(Transform t)
    {
        if (t == null) return;
        posedBones.Add(t);
        restLocal.Add(t.localRotation);
    }

    void AddFinger(List<Finger> list, HumanBodyBones a, HumanBodyBones b, HumanBodyBones c)
    {
        Transform ta = Bone(a), tb = Bone(b), tc = Bone(c);
        if (ta == null || tb == null || tc == null) return;
        Remember(ta); Remember(tb); Remember(tc);
        // the last joint has no child bone, so store its direction from the middle joint
        Vector3 dir = (tc.position - tb.position).normalized;
        list.Add(new Finger { a = ta, b = tb, c = tc, cDirLocal = Quaternion.Inverse(tc.rotation) * dir });
    }

    // ================= network =================
    void StartListening()
    {
        try
        {
            udp = new UdpClient(listenPort);
            running = true;
            receiveThread = new Thread(ReceiveLoop) { IsBackground = true };
            receiveThread.Start();
            Debug.Log("[Avatar] Listening on UDP " + listenPort);
        }
        catch (Exception e)
        {
            Debug.LogError("[Avatar] Could not open UDP " + listenPort + ": " + e.Message);
        }
    }

    // One message from the Java server - from UDP (Editor / Windows) or the WebSocket (web build)
    void ProcessMessage(string msg)
    {
        var inv = System.Globalization.CultureInfo.InvariantCulture;
        var num = System.Globalization.NumberStyles.Float;
        string[] p = msg.Split('|');
        if (p[0] == "ANGLE" && p.Length >= 2)
        {
            float.TryParse(p[1], num, inv, out netThigh);
            if (p.Length >= 3) float.TryParse(p[2], num, inv, out netBack);
            Interlocked.Exchange(ref lastPacketTicks, DateTime.UtcNow.Ticks);
        }
        else if (p[0] == "REP")
        {
            repEvents.Enqueue(msg);
        }
    }

    // ---- web build: live data through a WebSocket (browsers can't receive UDP) ----
#if UNITY_WEBGL && !UNITY_EDITOR
    [System.Runtime.InteropServices.DllImport("__Internal")]
    static extern void SmartGymConnect(string url, string objectName);
#endif

    // Live sources in the web build: the Java server (WebSocket) or the ESP32 itself over USB (Web Serial).
    // USB wins when both are connected, so each rep is shown once.
    bool wsLive, serialLive;

    // called by the browser: Assets/Plugins/WebGL/SmartGymSocket.jslib
    public void OnSocketMessage(string msg) { if (!serialLive) ProcessMessage(msg.Trim()); }
    public void OnSocketStatus(string status) { wsLive = status == "open"; UpdateLiveMode(); }

    // called by the page's USB script: docs/smartgym-serial.js
    public void OnSerialMessage(string msg) { ProcessMessage(msg.Trim()); }
    public void OnSerialStatus(string status) { serialLive = status == "open"; UpdateLiveMode(); }

    void UpdateLiveMode()
    {
        bool live = wsLive || serialLive;
        if (useTestSlider == live)          // only when it changes
        {
            useTestSlider = !live;          // live data when connected, sliders otherwise
            testInRep = false;
            Debug.Log("[Avatar] " + (live ? "live data" : "test mode"));
        }
    }

    void ReceiveLoop()
    {
        IPEndPoint any = new IPEndPoint(IPAddress.Any, 0);
        while (running)
        {
            try
            {
                byte[] data = udp.Receive(ref any);
                ProcessMessage(Encoding.UTF8.GetString(data).Trim());
            }
            catch (SocketException) { }
            catch (ObjectDisposedException) { break; }
        }
    }

    void OnDestroy()
    {
        running = false;
        udp?.Close();
    }

    void OnApplicationQuit() => OnDestroy();

    // ================= per frame =================
    void Update()
    {
        double secs = (DateTime.UtcNow.Ticks - Interlocked.Read(ref lastPacketTicks)) / 1e7;
#if !UNITY_WEBGL || UNITY_EDITOR
        // live data from the ESP32 always wins over the test sliders,
        // so a build made with Use Test Slider ticked can't get stuck in test mode
        if (useTestSlider && Interlocked.Read(ref lastPacketTicks) != 0 && secs < 1.0)
        {
            useTestSlider = false;
            testInRep = false;
        }
#endif
        float targetThigh = useTestSlider ? testThighAngle : netThigh;
        float targetBack = useTestSlider ? testBackAngle : netBack;
        if (useTestSlider) JudgeTestRep(testThighAngle, testBackAngle);

        float k = 1f - Mathf.Exp(-smoothing * Time.deltaTime);
        thigh = Mathf.Lerp(thigh, Mathf.Clamp(targetThigh, 0f, 110f), k);
        float wantBack = targetBack >= 0 ? targetBack : thigh * autoLeanRatio;
        back = Mathf.Lerp(back, Mathf.Clamp(wantBack, 0f, maxLean), k);

        if (useTestSlider) { if (flashUntil == 0) SetText(statusText, "Test mode: move the sliders or press a squat button"); }
        else if (flashUntil == 0) SetText(statusText, secs < 1.0 ? "ESP32: connected" : "ESP32: no data");
        SetText(angleText, $"Thigh angle: {thigh:0}°");
        if (!useTestSlider && netBack < 0) SetText(backText, "Back lean: --");
        else SetText(backText, $"Back lean: {back:0}°");

        while (repEvents.TryDequeue(out string msg)) HandleRep(msg);

        if (flashUntil > 0 && Time.time > flashUntil)
        {
            RestoreColors();
            flashUntil = 0;
        }
    }

    void LateUpdate()
    {
        Vector3 F = transform.forward, U = transform.up, R = transform.right;

        // 1. start every frame from the T-pose at the base position
        transform.position = basePosition;
        for (int i = 0; i < posedBones.Count; i++) posedBones[i].localRotation = restLocal[i];

        float th = thigh * Mathf.Deg2Rad;
        float sh = Mathf.Min(thigh * shinRatio, maxShinTilt) * Mathf.Deg2Rad;
        float lean = back * Mathf.Deg2Rad;

        // 2. torso: flat back, leaning forward from the hips
        Vector3 torsoUp  = U * Mathf.Cos(lean) + F * Mathf.Sin(lean);
        Vector3 torsoFwd = F * Mathf.Cos(lean) - U * Mathf.Sin(lean);
        Aim(spine, head, torsoUp);

        // 3. legs: each leg works in its own toe-out direction so the knees track over the toes
        PoseLeg(upLegL, lowLegL, footL, -1f, legSideL, th, sh, F, U, R);
        PoseLeg(upLegR, lowLegR, footR, +1f, legSideR, th, sh, F, U, R);

        // 4. feet flat on the floor, turned out
        footL.rotation = Quaternion.AngleAxis(-toeOutDeg, U) * transform.rotation * footLRel;
        footR.rotation = Quaternion.AngleAxis(+toeOutDeg, U) * transform.rotation * footRRel;

        // 5. arms and hands
        if (armStyle == ArmStyle.StraightForward)
        {
            // both arms straight out in front, level with the floor, parallel, palms down
            float r = armRaiseDeg * Mathf.Deg2Rad;
            Vector3 armDir = (F * Mathf.Cos(r) + U * Mathf.Sin(r)).normalized;
            Aim(upArmL, lowArmL, armDir);
            Aim(upArmR, lowArmR, armDir);
            Aim(lowArmL, handL, armDir);
            Aim(lowArmR, handR, armDir);
            // roll each forearm around its own length so the palms face down;
            // the wrist and fingers stay straight in line with the arm
            RollToPalm(lowArmL, handL, palmLocalL, -U, armDir);
            RollToPalm(lowArmR, handR, palmLocalR, -U, armDir);
        }
        else if (armStyle == ArmStyle.Clasped)
        {
            Vector3 shoulderMid = (upArmL.position + upArmR.position) * 0.5f;
            float armLen = upperArmLen + foreArmLen;
            Vector3 handsCentre = shoulderMid - torsoUp * (handsDown * armLen) + torsoFwd * (handsForward * armLen);
            float halfGap = 0.03f * armLen;   // palms just touching
            Vector3 elbowHint = -torsoUp + torsoFwd * 0.2f;

            ArmIK(upArmL, lowArmL, handL, handsCentre - R * halfGap, elbowHint - R * 0.5f);
            ArmIK(upArmR, lowArmR, handR, handsCentre + R * halfGap, elbowHint + R * 0.5f);

            // palms face each other
            TurnPalm(handL, palmLocalL, R);
            TurnPalm(handR, palmLocalR, -R);

            CurlFingers(fingersL, handL, palmLocalL);
            CurlFingers(fingersR, handR, palmLocalR);
        }
        else
        {
            Aim(upArmL, lowArmL, (-torsoUp - R * 0.12f).normalized);
            Aim(upArmR, lowArmR, (-torsoUp + R * 0.12f).normalized);
            Aim(lowArmL, handL, (-torsoUp + torsoFwd * 0.15f).normalized);
            Aim(lowArmR, handR, (-torsoUp + torsoFwd * 0.15f).normalized);
        }

        // 6. head: neutral spine, looking slightly down with the torso
        head.rotation = Quaternion.AngleAxis(back * headFollow, R) * transform.rotation * headRel;

        // 7. move the whole body so the feet stay exactly where they started
        Vector3 anchor = transform.TransformPoint(footAnchorLocal);
        Vector3 feetNow = (footL.position + footR.position) * 0.5f;
        transform.position += anchor - feetNow;
    }

    void PoseLeg(Transform upper, Transform lower, Transform foot, float side, float restSide,
                 float th, float sh, Vector3 F, Vector3 U, Vector3 R)
    {
        // forward direction for this leg, turned out with the toes
        Vector3 legFwd = Quaternion.AngleAxis(side * toeOutDeg, U) * F;
        float spread = Mathf.Clamp(restSide + side * Mathf.Sin(stanceSpreadDeg * Mathf.Deg2Rad), -0.5f, 0.5f);

        Vector3 thighDir = -U * Mathf.Cos(th) + legFwd * Mathf.Sin(th);
        Vector3 shinDir  = -U * Mathf.Cos(sh) - legFwd * Mathf.Sin(sh);
        Aim(upper, lower, WithSide(thighDir, R, spread));
        Aim(lower, foot,  WithSide(shinDir,  R, spread));
    }

    /// Two-bone IK: places the hand at target, bending the elbow toward the hint direction.
    void ArmIK(Transform upper, Transform lower, Transform hand, Vector3 target, Vector3 hint)
    {
        Vector3 s = upper.position;
        float a = upperArmLen, b = foreArmLen;
        Vector3 toT = target - s;
        float d = Mathf.Clamp(toT.magnitude, Mathf.Abs(a - b) + 0.001f, a + b - 0.001f);
        Vector3 dir = toT.normalized;

        float cosA = Mathf.Clamp((a * a + d * d - b * b) / (2f * a * d), -1f, 1f);
        float sinA = Mathf.Sqrt(1f - cosA * cosA);
        Vector3 pole = hint - dir * Vector3.Dot(hint, dir);
        if (pole.sqrMagnitude < 1e-6f) pole = -transform.up;
        pole.Normalize();

        Vector3 elbow = s + dir * (a * cosA) + pole * (a * sinA);
        Aim(upper, lower, elbow - s);
        Aim(lower, hand, (s + dir * d) - lower.position);
    }

    /// Twists a bone around the given axis only, until the hand's palm faces wantedNormal.
    static void RollToPalm(Transform bone, Transform hand, Vector3 palmLocal, Vector3 wantedNormal, Vector3 axis)
    {
        Vector3 now = Vector3.ProjectOnPlane(hand.rotation * palmLocal, axis);
        Vector3 want = Vector3.ProjectOnPlane(wantedNormal, axis);
        if (now.sqrMagnitude < 1e-8f || want.sqrMagnitude < 1e-8f) return;
        float angle = Vector3.SignedAngle(now, want, axis);
        bone.rotation = Quaternion.AngleAxis(angle, axis) * bone.rotation;
    }

    static void TurnPalm(Transform hand, Vector3 palmLocal, Vector3 wantedNormal)
    {
        Vector3 now = hand.rotation * palmLocal;
        hand.rotation = Quaternion.FromToRotation(now, wantedNormal) * hand.rotation;
    }

    void CurlFingers(List<Finger> fingers, Transform hand, Vector3 palmLocal)
    {
        float t = fingerCurl / 90f;
        foreach (Finger f in fingers)
        {
            CurlJoint(f.a, f.b.position - f.a.position, hand, palmLocal, t);
            CurlJoint(f.b, f.c.position - f.b.position, hand, palmLocal, t);
            CurlJoint(f.c, f.c.rotation * f.cDirLocal, hand, palmLocal, t);
        }
    }

    static void CurlJoint(Transform joint, Vector3 dir, Transform hand, Vector3 palmLocal, float t)
    {
        if (dir.sqrMagnitude < 1e-8f) return;
        Vector3 palmNormal = hand.rotation * palmLocal;
        Vector3 target = Vector3.Slerp(dir.normalized, palmNormal, t);
        joint.rotation = Quaternion.FromToRotation(dir, target) * joint.rotation;
    }

    /// Rotates a bone in world space so that the direction bone -> child points along dir.
    static void Aim(Transform bone, Transform child, Vector3 dir)
    {
        Vector3 current = child.position - bone.position;
        if (current.sqrMagnitude < 1e-8f || dir.sqrMagnitude < 1e-8f) return;
        bone.rotation = Quaternion.FromToRotation(current, dir) * bone.rotation;
    }

    /// Adds a sideways component (stance width) to a leg direction.
    static Vector3 WithSide(Vector3 dir, Vector3 right, float side)
    {
        return (dir.normalized * Mathf.Sqrt(1f - side * side) + right * side).normalized;
    }

    // ================= test mode =================
    void JudgeTestRep(float t, float b)
    {
        if (!testInRep && t > testStartAngle) { testInRep = true; testMaxThigh = t; testMaxBack = b; }
        if (!testInRep) return;
        testMaxThigh = Mathf.Max(testMaxThigh, t);
        testMaxBack  = Mathf.Max(testMaxBack, b);
        if (t >= testEndAngle) return;

        testInRep = false;
        bool deep = testMaxThigh >= testGoodDepth, upright = testMaxBack <= testMaxLean;
        bool ok = deep && upright;
        testTotal++; if (ok) testGood++;
        string reason = ok ? "OK" : (!deep && !upright ? "BOTH" : (!deep ? "DEPTH" : "LEAN"));
        var inv = System.Globalization.CultureInfo.InvariantCulture;
        HandleRep(string.Format(inv, "REP|{0}|{1:0}|{2}|{3}|{4:0}|{5}",
            ok ? "CORRECT" : "WRONG", testMaxThigh, testTotal, testGood, testMaxBack, reason));
    }

    System.Collections.IEnumerator PlayRep(float depth, float lean)
    {
        float startT = testThighAngle, startB = testBackAngle;
        for (float k = 0; k < 1f; k += Time.deltaTime / 0.8f)
        {
            float e = Mathf.SmoothStep(0, 1, k);
            testThighAngle = Mathf.Lerp(startT, depth, e); testBackAngle = Mathf.Lerp(startB, lean, e);
            yield return null;
        }
        testThighAngle = depth; testBackAngle = lean;
        yield return new WaitForSeconds(0.4f);
        for (float k = 0; k < 1f; k += Time.deltaTime / 0.8f)
        {
            float e = Mathf.SmoothStep(0, 1, k);
            testThighAngle = Mathf.Lerp(depth, 0, e); testBackAngle = Mathf.Lerp(lean, 0, e);
            yield return null;
        }
        testThighAngle = 0; testBackAngle = 0;
        testRoutine = null;
    }

    void StartRep(float depth, float lean)
    {
        if (testRoutine != null) StopCoroutine(testRoutine);
        testRoutine = StartCoroutine(PlayRep(depth, lean));
    }

    void OnGUI()
    {
        if (!useTestSlider || !showTestControls) return;
        float s = Screen.height / 720f;                       // scale with the screen
        GUI.matrix = Matrix4x4.Scale(new Vector3(s, s, 1));
        float w = 460, h = 150, x = 16, y = Screen.height / s - h - 16;   // bottom-left, clear of the avatar

        GUI.Box(new Rect(x, y, w, h), GUIContent.none);
        var label = new GUIStyle(GUI.skin.label) { fontSize = 16 };
        var button = new GUIStyle(GUI.skin.button) { fontSize = 15 };

        GUI.Label(new Rect(x + 14, y + 10, 120, 26), $"Thigh  {testThighAngle:0}°", label);
        testThighAngle = GUI.HorizontalSlider(new Rect(x + 140, y + 18, w - 160, 20), testThighAngle, 0, 110);
        GUI.Label(new Rect(x + 14, y + 44, 120, 26), $"Back  {testBackAngle:0}°", label);
        testBackAngle = GUI.HorizontalSlider(new Rect(x + 140, y + 52, w - 160, 20), testBackAngle, 0, 70);

        float bw = (w - 28 - 16) / 3;
        if (GUI.Button(new Rect(x + 14, y + 90, bw, 44), "Good squat", button))          StartRep(92, 30);
        if (GUI.Button(new Rect(x + 22 + bw, y + 90, bw, 44), "Half squat", button))     StartRep(55, 15);
        if (GUI.Button(new Rect(x + 30 + 2 * bw, y + 90, bw, 44), "Leaning", button))    StartRep(85, 55);
    }

    // ================= feedback =================
    void HandleRep(string msg)
    {
        // REP|WRONG|86|5|4|58|LEAN   (older servers send only the first 5 parts)
        string[] p = msg.Split('|');
        if (p.Length < 5) return;
        var inv = System.Globalization.CultureInfo.InvariantCulture;
        var num = System.Globalization.NumberStyles.Float;

        bool correct = p[1] == "CORRECT";
        float.TryParse(p[2], num, inv, out float depth);
        int.TryParse(p[3], out int total);
        int.TryParse(p[4], out int good);
        float repBack = -1f;
        if (p.Length >= 6) float.TryParse(p[5], num, inv, out repBack);
        string reason = p.Length >= 7 ? p[6] : (correct ? "OK" : "DEPTH");
        float acc = total > 0 ? 100f * good / total : 0f;

        SetText(repsText, $"Reps: {total}   Correct: {good}   Wrong: {total - good}");
        SetText(accuracyText, $"Accuracy: {acc:0}%");

        string backPart = repBack >= 0 ? $", back {repBack:0}°" : "";
        string status;
        switch (reason)
        {
            case "OK":    status = $"CORRECT (depth {depth:0}°{backPart})"; break;
            case "LEAN":  status = $"WRONG - keep your chest up (back {repBack:0}°)"; break;
            case "BOTH":  status = $"WRONG - go deeper and keep your chest up"; break;
            default:      status = $"WRONG - go deeper (depth {depth:0}°)"; break;
        }
        SetText(statusText, status);

        Flash(correct ? correctColor : wrongColor);
    }

    void Flash(Color c)
    {
        foreach (Renderer r in renderers)
            foreach (Material m in r.materials) SetColor(m, c);
        flashUntil = Time.time + flashSeconds;
    }

    void RestoreColors()
    {
        for (int i = 0; i < renderers.Length; i++)
        {
            Material[] mats = renderers[i].materials;
            for (int m = 0; m < mats.Length; m++) SetColor(mats[m], originalColors[i][m]);
        }
    }

    static Color GetColor(Material m) =>
        m.HasProperty("_BaseColor") ? m.GetColor("_BaseColor") :
        m.HasProperty("_Color") ? m.GetColor("_Color") : Color.white;

    static void SetColor(Material m, Color c)
    {
        if (m.HasProperty("_BaseColor")) m.SetColor("_BaseColor", c);
        else if (m.HasProperty("_Color")) m.SetColor("_Color", c);
    }

    static void SetText(TMP_Text t, string s)
    {
        if (t != null) t.text = s;
    }
}
