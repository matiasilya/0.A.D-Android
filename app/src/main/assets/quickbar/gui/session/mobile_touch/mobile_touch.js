/**
 * mobile_touch.js — Kontrol Layar Sentuh Gaya Rusted Warfare / Siege Up! untuk 0 A.D. 0.28.0 (v14)
 *
 * Perbaikan v14:
 * - Fix posisi kotak seleksi 100% akurat mengikuti jari (override updateBandbox pakai skala GUI aktif)
 * - Fix pan kamera super mulus anti-nyendat & anti-mental balik (proyeksi bidang datar berbasis yaw/zoom,
 *   anti-lonjakan multi-touch, guard pinch-zoom 240ms, & reset pointer global sebelum GUI)
 * - Fix tap gerak/pilih akurat (pakai koordinat pendaratan jari + blokir klik-kanan long-press liar)
 * - Fix modal Options / Menu tidak terpotong (menuScale 1.18x)
 */

var g_MT = {
	initialized: false,
	boxMode: false,
	boxDragStarted: false,
	pointerDown: false,
	isPanning: false,
	startX: 0,
	startY: 0,
	lastX: 0,
	lastY: 0,
	dragThresholdPx: 22,
	maxSingleJumpPx: 180,
	lastZoom: null,
	pinchCooldownUntil: 0,
	rotHoldDir: 0,       // -1 = left, +1 = right, 0 = none
	rotHoldMs: 0,
	lastTickMs: 0,
	menuScale: 1.18,
	matchScale: 1.85,
	currentScale: 1.18,
	waitingModalReturn: false,
	origHandleBeforeGui: null,
	origHandleAfterGui: null,
	origOnTick: null
};

function mt_obj(name) {
	return Engine.TryGetGUIObjectByName ? Engine.TryGetGUIObjectByName(name) : Engine.GetGUIObjectByName(name);
}

function mt_setScale(scale) {
	g_MT.currentScale = scale;
	if (typeof Engine.SetGUIScale === "function") {
		Engine.SetGUIScale(scale);
	}
	// Sync in-memory gui.scale (without writing to disk) so vanilla helpers like bandbox always match live scale
	try {
		if (typeof Engine.ConfigDB_CreateValue === "function") {
			Engine.ConfigDB_CreateValue("user", "gui.scale", String(scale));
		}
	} catch (e) {}
}

function mt_setBoxMode(active) {
	g_MT.boxMode = !!active;
	g_MT.boxDragStarted = false;
	g_MT.pointerDown = false;
	g_MT.isPanning = false;
	var btn = mt_obj("mt_box_btn");
	if (btn) {
		var sp = g_MT.boxMode
			? "stretched:session/mobile_touch/btn_box_active.png"
			: "stretched:session/mobile_touch/btn_box.png";
		btn.sprite = sp;
		btn.sprite_over = sp;
	}
	var badge = mt_obj("mt_box_badge");
	if (badge) {
		badge.hidden = !g_MT.boxMode;
	}
}

function mt_isBuildingMode() {
	return (typeof placementSupport !== "undefined" &&
		placementSupport &&
		placementSupport.mode === "building" &&
		typeof inputState !== "undefined" &&
		(inputState === INPUT_BUILDING_PLACEMENT || inputState === INPUT_BUILDING_CLICK));
}

function mt_isMenuOpen() {
	return (typeof g_Menu !== "undefined" && g_Menu && !!g_Menu.isOpen);
}

function mt_updateHudVisibility() {
	var menuOpen = mt_isMenuOpen();
	var inBuild = mt_isBuildingMode();

	var camBar = mt_obj("mt_cam_bar");
	if (camBar) camBar.hidden = menuOpen;

	var sideBar = mt_obj("mt_side_bar");
	if (sideBar) sideBar.hidden = menuOpen;

	var buildBar = mt_obj("mt_build_bar");
	if (buildBar) {
		buildBar.hidden = menuOpen || !inBuild;
	}

	var badge = mt_obj("mt_box_badge");
	if (badge) {
		badge.hidden = menuOpen || !g_MT.boxMode;
	}

	var deselBtn = mt_obj("mt_deselect_btn");
	if (deselBtn) {
		var hasSel = (typeof g_Selection !== "undefined" && g_Selection && g_Selection.size() > 0);
		deselBtn.hidden = menuOpen || !hasSel || inBuild;
	}

	if (inBuild && g_MT.boxMode) {
		mt_setBoxMode(false);
	}
}

function mt_checkPinchZoom() {
	var zoom = Engine.GetCameraZoom();
	if (typeof zoom !== "number") return false;
	if (g_MT.lastZoom !== null && Math.abs(zoom - g_MT.lastZoom) > 0.12) {
		g_MT.lastZoom = zoom;
		g_MT.pinchCooldownUntil = Date.now() + 240;
		g_MT.pointerDown = false;
		g_MT.isPanning = false;
		return true;
	}
	g_MT.lastZoom = zoom;
	return Date.now() < g_MT.pinchCooldownUntil;
}

function mt_beginDrag(x, y) {
	g_MT.pointerDown = true;
	g_MT.isPanning = false;
	g_MT.startX = x;
	g_MT.startY = y;
	g_MT.lastX = x;
	g_MT.lastY = y;
}

function mt_getScreenHeightPx() {
	try {
		var sess = mt_obj("session");
		if (sess && typeof sess.getComputedSize === "function") {
			var cs = sess.getComputedSize();
			if (cs && cs.bottom > 100) {
				return cs.bottom * (g_MT.currentScale || 1.85);
			}
		}
	} catch (e) {}
	return 1080;
}

function mt_panCameraInstant(x, y) {
	if (mt_checkPinchZoom()) {
		g_MT.lastX = x;
		g_MT.lastY = y;
		return;
	}

	var dxPx = x - g_MT.lastX;
	var dyPx = y - g_MT.lastY;
	g_MT.lastX = x;
	g_MT.lastY = y;

	// Reject sudden multi-touch finger-swap teleports
	var stepPx = Math.hypot(dxPx, dyPx);
	if (stepPx < 0.5 || stepPx > g_MT.maxSingleJumpPx) return;

	var pos = Engine.GetCameraPosition();
	var rot = Engine.GetCameraRotation();
	var zoom = Engine.GetCameraZoom();
	if (!pos || !rot || typeof zoom !== "number") return;

	// Smooth 1:1 yaw-aligned screen-space pan (no 3D cliff raycast spikes, no fighting FocusHeight)
	var screenH = mt_getScreenHeightPx();
	var pitchSin = Math.max(0.45, Math.sin(rot.x || 0.72));
	var scaleX = (zoom * 0.92) / screenH;
	var scaleY = (zoom * 0.92) / (screenH * pitchSin);

	// Grab-and-pull map feel: drag finger right -> camera moves left; drag finger down -> camera moves forward (+Z at rotY=0)
	var moveRightward = -dxPx * scaleX;
	var moveForward = dyPx * scaleY;

	var s = Math.sin(rot.y);
	var c = Math.cos(rot.y);
	var deltaX = (c * moveRightward) + (s * moveForward);
	var deltaZ = (-s * moveRightward) + (c * moveForward);

	Engine.SetCameraData(pos.x + deltaX, pos.y, pos.z + deltaZ, rot.x, rot.y, zoom);
}

function mt_rotateCamera(deltaDeg) {
	var pos = Engine.GetCameraPosition();
	var rot = Engine.GetCameraRotation();
	var zoom = Engine.GetCameraZoom();
	if (pos && rot && typeof zoom === "number") {
		var rad = deltaDeg * Math.PI / 180;
		Engine.SetCameraData(pos.x, pos.y, pos.z, rot.x, rot.y + rad, zoom);
	}
}

function mt_resetCameraNorth() {
	var pos = Engine.GetCameraPosition();
	var rot = Engine.GetCameraRotation();
	var zoom = Engine.GetCameraZoom();
	if (pos && rot && typeof zoom === "number") {
		Engine.SetCameraData(pos.x, pos.y, pos.z, rot.x, 0, zoom);
	}
}

function mt_processHoldRotate() {
	var now = Date.now();
	var dt = g_MT.lastTickMs ? Math.min(now - g_MT.lastTickMs, 100) : 16;
	g_MT.lastTickMs = now;

	mt_checkPinchZoom();

	if (g_MT.rotHoldDir !== 0) {
		g_MT.rotHoldMs += dt;
		if (g_MT.rotHoldMs >= 180) {
			// Smooth continuous rotation at ~90 deg/sec while holding button
			mt_rotateCamera(g_MT.rotHoldDir * (90 * dt / 1000));
		}
	}
}

function mt_pickEntityForgiving(x, y, allowRadius) {
	var ent = Engine.PickEntityAtPoint(x, y);
	if (ent != INVALID_ENTITY || !allowRadius) return ent;
	var offsets = [[-14, 0], [14, 0], [0, -14], [0, 14]];
	for (var i = 0; i < offsets.length; i++) {
		var e2 = Engine.PickEntityAtPoint(x + offsets[i][0], y + offsets[i][1]);
		if (e2 != INVALID_ENTITY) return e2;
	}
	return INVALID_ENTITY;
}

function mt_handleTapNormal(tapX, tapY) {
	if (Date.now() < g_MT.pinchCooldownUntil) return true;
	if (typeof g_MiniMapPanel !== "undefined" && g_MiniMapPanel && g_MiniMapPanel.isMouseOverMiniMap()) {
		return false;
	}

	var hasSel = (typeof g_Selection !== "undefined" && g_Selection && g_Selection.size() > 0);
	// When nothing is selected, use forgiving ±14px pick radius so small units are easy to tap;
	// when units ARE selected, use exact tap point so Move commands near units are never hijacked.
	var ent = mt_pickEntityForgiving(tapX, tapY, !hasSel);
	var tapEv = { "type": "mousebuttonup", "button": SDL_BUTTON_LEFT, "x": tapX, "y": tapY };

	// 1. Tap on own unit/building -> select it (unless workers should repair/garrison/returnresource/heal)
	if (ent != INVALID_ENTITY && typeof ownsEntity === "function" && ownsEntity(ent)) {
		if (hasSel && typeof determineAction === "function" && typeof doAction === "function") {
			var act = determineAction(tapX, tapY, false);
			if (act && (act.type === "repair" || act.type === "garrison" || act.type === "returnresource" || act.type === "heal")) {
				return doAction(act, tapEv);
			}
		}
		g_Selection.reset();
		g_Selection.addList([ent]);
		return true;
	}

	// 2. Units already selected -> 1-tap Move / Attack / Gather / Action at exact tap coordinate
	if (hasSel && typeof determineAction === "function" && typeof doAction === "function") {
		var action = determineAction(tapX, tapY, false);
		if (action) {
			return doAction(action, tapEv);
		}
	}

	// 3. Nothing selected, tapped enemy/neutral -> inspect
	if (ent != INVALID_ENTITY && typeof g_Selection !== "undefined") {
		g_Selection.reset();
		g_Selection.addList([ent]);
		return true;
	}

	return true;
}

function mt_handleInputBeforeGui(ev, hoveredObject) {
	if (g_MT.waitingModalReturn && ev && (ev.type === "mousebuttondown" || ev.type === "mousemotion")) {
		g_MT.waitingModalReturn = false;
		mt_setScale(g_MT.matchScale);
	}

	if (ev && ev.type === "mousebuttonup") {
		// Release hold-rotate anywhere on screen
		if (g_MT.rotHoldDir !== 0) {
			g_MT.rotHoldDir = 0;
			g_MT.rotHoldMs = 0;
		}
		// Prevent stuck pointerDown if finger lifted over a GUI button/panel
		if (hoveredObject != null && g_MT.pointerDown) {
			g_MT.pointerDown = false;
			g_MT.isPanning = false;
		}
	}

	var wasBandboxing = (typeof inputState !== "undefined" && inputState === INPUT_BANDBOXING);
	var res = g_MT.origHandleBeforeGui ? g_MT.origHandleBeforeGui(ev, hoveredObject) : false;

	if (g_MT.boxMode && wasBandboxing && ev && ev.type === "mousebuttonup" && ev.button === SDL_BUTTON_LEFT) {
		mt_setBoxMode(false);
	}
	return res;
}

function mt_handleInputAfterGui(ev) {
	if (!ev) return false;

	// Always recover if accidental right-click put engine into freehand unit-position drag
	if (typeof inputState !== "undefined" &&
		(inputState === INPUT_UNIT_POSITION_START || inputState === INPUT_UNIT_POSITION)) {
		inputState = INPUT_NORMAL;
	}

	// Box Select Mode: delegate directly to vanilla bandbox selection (now pixel-accurate via overridden updateBandbox)
	if (g_MT.boxMode) {
		if (ev.type === "mousebuttondown" && ev.button === SDL_BUTTON_LEFT) {
			g_MT.boxDragStarted = true;
		}
		var res = g_MT.origHandleAfterGui ? g_MT.origHandleAfterGui(ev) : false;
		if (g_MT.boxDragStarted && ev.type === "mousebuttonup" && ev.button === SDL_BUTTON_LEFT) {
			mt_setBoxMode(false);
		}
		return res;
	}

	// Building placement mode (non-wall): 1-finger drag pans camera smoothly, 1-tap moves preview ONLY
	if (mt_isBuildingMode()) {
		if (ev.button === SDL_BUTTON_RIGHT) {
			return true;
		}
		if (ev.type === "mousebuttondown" && ev.button === SDL_BUTTON_LEFT) {
			if (!mt_checkPinchZoom()) {
				mt_beginDrag(ev.x, ev.y);
			}
			return true;
		}
		if (ev.type === "mousemotion") {
			if (!g_MT.pointerDown) return true;
			if (mt_checkPinchZoom()) return true;
			if (!g_MT.isPanning) {
				var dist = Math.hypot(ev.x - g_MT.startX, ev.y - g_MT.startY);
				if (dist >= g_MT.dragThresholdPx) {
					g_MT.isPanning = true;
					g_MT.lastX = ev.x;
					g_MT.lastY = ev.y;
				}
			} else {
				mt_panCameraInstant(ev.x, ev.y);
			}
			return true;
		}
		if (ev.type === "mousebuttonup" && ev.button === SDL_BUTTON_LEFT) {
			var wasPan = g_MT.isPanning;
			var tapX = g_MT.startX;
			var tapY = g_MT.startY;
			g_MT.pointerDown = false;
			g_MT.isPanning = false;
			if (!wasPan && Date.now() >= g_MT.pinchCooldownUntil) {
				placementSupport.position = Engine.GetTerrainAtScreenPoint(tapX, tapY);
				if (typeof updateBuildingPlacementPreview === "function") {
					updateBuildingPlacementPreview();
				}
			}
			return true;
		}
	}

	// Normal mode: 1-finger drag pans camera smoothly, 1-tap selects or moves/attacks/gathers
	if (typeof inputState !== "undefined" && inputState === INPUT_NORMAL) {
		// Swallow stray Android long-press right-clicks so they never issue wrong orders or freeze controls
		if (ev.button === SDL_BUTTON_RIGHT) {
			return true;
		}
		if (ev.type === "mousebuttondown" && ev.button === SDL_BUTTON_LEFT) {
			if (!mt_checkPinchZoom()) {
				mt_beginDrag(ev.x, ev.y);
			}
			return true;
		}
		if (ev.type === "mousemotion" && g_MT.pointerDown) {
			if (mt_checkPinchZoom()) return true;
			if (!g_MT.isPanning) {
				var d = Math.hypot(ev.x - g_MT.startX, ev.y - g_MT.startY);
				if (d >= g_MT.dragThresholdPx) {
					g_MT.isPanning = true;
					// Re-anchor at threshold crossing so there is zero initial lurch
					g_MT.lastX = ev.x;
					g_MT.lastY = ev.y;
				}
			} else {
				mt_panCameraInstant(ev.x, ev.y);
			}
			return true;
		}
		if (ev.type === "mousebuttonup" && ev.button === SDL_BUTTON_LEFT && g_MT.pointerDown) {
			var didPan = g_MT.isPanning;
			var tapX2 = g_MT.startX;
			var tapY2 = g_MT.startY;
			var upDrift = Math.hypot(ev.x - tapX2, ev.y - tapY2);
			g_MT.pointerDown = false;
			g_MT.isPanning = false;
			if (didPan || upDrift > g_MT.dragThresholdPx * 2.5) {
				return true;
			}
			return mt_handleTapNormal(tapX2, tapY2);
		}
	}

	return g_MT.origHandleAfterGui ? g_MT.origHandleAfterGui(ev) : false;
}

function mt_setupDynamicGuiScale() {
	if (typeof Engine.SetGUIScale !== "function") return;
	if (g_MT._scaleHooked) return;
	g_MT._scaleHooked = true;

	try {
		var raw = Engine.ConfigDB_GetValue ? Engine.ConfigDB_GetValue("user", "gui.matchscale") : "";
		var parsed = parseFloat(raw);
		if (!isNaN(parsed) && parsed >= 1.0 && parsed <= 2.2) {
			g_MT.matchScale = parsed;
		}
	} catch (e) {}

	// Apply user's comfortable Match UI scale right now inside the match
	mt_setScale(g_MT.matchScale);

	// Wrap g_Menu buttons (Options, Hotkeys, Save, Load, Manual, Resign, Exit) WITHOUT touching read-only Engine methods
	try {
		var panel = mt_obj("menuButtonPanel");
		if (panel && panel.children) {
			for (var i = 0; i < panel.children.length; i++) {
				(function(btn) {
					if (!btn || typeof btn.onPress !== "function") return;
					var cap = (btn.caption || "").toLowerCase();
					// Keep Pause / Resume / Chat at match scale; drop to safe 1.18x for Options, Save, Load, Hotkeys, Manual, Exit
					if (cap.indexOf("resume") !== -1 || cap.indexOf("pause") !== -1 || cap.indexOf("chat") !== -1) {
						return;
					}
					var origPress = btn.onPress;
					btn.onPress = function() {
						g_MT.waitingModalReturn = true;
						mt_setScale(g_MT.menuScale);
						return origPress.apply(this, arguments);
					};
				})(panel.children[i]);
			}
		}
	} catch (e) {
		// silenced for clean UI
	}

	// Also hook top-panel modal buttons (structree / civinfo / manual if present)
	var modalBtnNames = ["civIconOverlay", "civIcon", "structureTreeButton", "civInfoButton", "manualButton"];
	for (var j = 0; j < modalBtnNames.length; j++) {
		(function(b) {
			if (!b || typeof b.onPress !== "function") return;
			var origP = b.onPress;
			b.onPress = function() {
				g_MT.waitingModalReturn = true;
				mt_setScale(g_MT.menuScale);
				return origP.apply(this, arguments);
			};
		})(mt_obj(modalBtnNames[j]));
	}

	// Wrap global endGame() so exiting to Main Menu / Summary always restores safe 1.18x Menu scale
	if (typeof endGame === "function" && !g_MT._wrappedEndGame) {
		g_MT._wrappedEndGame = true;
		var origEndGame = endGame;
		endGame = function() {
			g_MT.waitingModalReturn = false;
			mt_setScale(g_MT.menuScale);
			return origEndGame.apply(this, arguments);
		};
	}
}

function mt_init() {
	if (g_MT.initialized) return;

	var boxBtn = mt_obj("mt_box_btn");
	if (!boxBtn) return;

	// Override vanilla updateBandbox so drawn selection box uses live g_MT.currentScale (zero 37% offset!)
	if (typeof updateBandbox === "function" && !g_MT._wrappedBandbox) {
		g_MT._wrappedBandbox = true;
		updateBandbox = function(bandbox, ev, hidden) {
			var scale = g_MT.currentScale || g_MT.matchScale || 1.85;
			var vMin = Vector2D.min(g_DragStart, ev);
			var vMax = Vector2D.max(g_DragStart, ev);
			bandbox.size = Math.round(vMin.x / scale) + " " + Math.round(vMin.y / scale) + " " + Math.round(vMax.x / scale) + " " + Math.round(vMax.y / scale);
			bandbox.hidden = hidden;
			return [vMin.x, vMin.y, vMax.x, vMax.y];
		};
	}

	boxBtn.onPress = function() {
		mt_setBoxMode(!g_MT.boxMode);
	};

	var deselBtn = mt_obj("mt_deselect_btn");
	if (deselBtn) {
		deselBtn.onPress = function() {
			if (typeof clearSelection === "function") clearSelection();
			else if (typeof g_Selection !== "undefined") g_Selection.reset();
			mt_setBoxMode(false);
		};
	}

	var rotL = mt_obj("mt_cam_rot_left");
	if (rotL) {
		rotL.onMouseLeftPress = function() {
			g_MT.rotHoldDir = -1;
			g_MT.rotHoldMs = 0;
		};
		rotL.onPress = function() {
			if (g_MT.rotHoldMs < 180) {
				mt_rotateCamera(-25);
			}
			g_MT.rotHoldDir = 0;
			g_MT.rotHoldMs = 0;
		};
	}

	var rotReset = mt_obj("mt_cam_rot_reset");
	if (rotReset) {
		rotReset.onPress = function() {
			mt_resetCameraNorth();
		};
	}

	var rotR = mt_obj("mt_cam_rot_right");
	if (rotR) {
		rotR.onMouseLeftPress = function() {
			g_MT.rotHoldDir = 1;
			g_MT.rotHoldMs = 0;
		};
		rotR.onPress = function() {
			if (g_MT.rotHoldMs < 180) {
				mt_rotateCamera(25);
			}
			g_MT.rotHoldDir = 0;
			g_MT.rotHoldMs = 0;
		};
	}

	var confirmBtn = mt_obj("mt_build_confirm");
	if (confirmBtn) {
		confirmBtn.onPress = function() {
			if (typeof placementSupport !== "undefined" && placementSupport.mode === "building") {
				if (!placementSupport.position) {
					var p = Engine.GetCameraPivot();
					if (p) placementSupport.position = p;
				}
				if (typeof tryPlaceBuilding === "function") {
					var ok = tryPlaceBuilding(false, false);
					if (ok) {
						inputState = INPUT_NORMAL;
					}
				}
			}
		};
	}

	var rotateBtn = mt_obj("mt_build_rotate");
	if (rotateBtn) {
		rotateBtn.onPress = function() {
			if (typeof placementSupport !== "undefined" && placementSupport.mode === "building") {
				placementSupport.angle = (placementSupport.angle || 0) + (Math.PI / 4);
				if (typeof updateBuildingPlacementPreview === "function") {
					updateBuildingPlacementPreview();
				}
			}
		};
	}

	var cancelBtn = mt_obj("mt_build_cancel");
	if (cancelBtn) {
		cancelBtn.onPress = function() {
			if (typeof placementSupport !== "undefined") {
				placementSupport.Reset();
			}
			inputState = INPUT_NORMAL;
		};
	}

	if (typeof handleInputBeforeGui === "function" && !g_MT.origHandleBeforeGui) {
		g_MT.origHandleBeforeGui = handleInputBeforeGui;
		handleInputBeforeGui = mt_handleInputBeforeGui;
	}

	if (typeof handleInputAfterGui === "function" && !g_MT.origHandleAfterGui) {
		g_MT.origHandleAfterGui = handleInputAfterGui;
		handleInputAfterGui = mt_handleInputAfterGui;
	}

	if (typeof onTick === "function" && !g_MT.origOnTick) {
		g_MT.origOnTick = onTick;
		onTick = function() {
			g_MT.origOnTick();
			mt_processHoldRotate();
			mt_updateHudVisibility();
		};
	}

	if (typeof startBuildingPlacement === "function" && !g_MT._wrappedStartBuild) {
		g_MT._wrappedStartBuild = true;
		var origStartBuild = startBuildingPlacement;
		startBuildingPlacement = function(buildTemplate, playerState) {
			origStartBuild(buildTemplate, playerState);
			if (typeof placementSupport !== "undefined" && placementSupport.mode === "building") {
				var pivot = Engine.GetCameraPivot();
				if (pivot) {
					placementSupport.position = pivot;
					if (typeof updateBuildingPlacementPreview === "function") {
						updateBuildingPlacementPreview();
					}
				}
			}
			mt_updateHudVisibility();
		};
	}

	// Localize Box Select badge to match Launcher language
	try {
		var badgeObj = mt_obj("mt_box_badge");
		if (badgeObj && Engine.ConfigDB_GetValue) {
			var ml = String(Engine.ConfigDB_GetValue("user", "gui.mobilelang") || "en").replace(/"/g, "").trim();
			badgeObj.caption = (ml === "id") ? "Pilih Banyak" : (ml === "fil" ? "Pumili ng Marami" : "Box Select");
		}
	} catch (e) {}

	g_MT.lastZoom = Engine.GetCameraZoom();
	mt_setupDynamicGuiScale();
	g_MT.initialized = true;
	// silenced for clean UI
}

if (typeof g_MT._registered === "undefined") {
	g_MT._registered = true;
	registerSimulationUpdateHandler(function() {
		if (!g_MT.initialized) {
			mt_init();
		}
		mt_updateHudVisibility();
	});
}
