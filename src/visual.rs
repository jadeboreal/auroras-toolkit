use eframe::egui::{self, Color32, Context, Rect, Sense, Stroke, Ui, Vec2};

#[derive(Clone, Copy)]
pub enum Icon {
    Home,
    Phone,
    Folder,
    Apps,
    Tools,
    Settings,
    Refresh,
    Install,
    Camera,
    Check,
    Link,
    Spark,
    Exit,
    Collapse,
    Expand,
    Battery,
    Imei,
    Book,
    Bolt,
    Power,
    Logs,
    Wifi,
    Terminal,
    ScreenTest,
    Info,
}

pub fn brand() -> egui::IconData {
    eframe::icon_data::from_png_bytes(include_bytes!("../assets/icon.png"))
        .expect("bundled Toolkit icon is valid")
}

pub fn brand_texture(ctx: &Context) -> egui::TextureHandle {
    let icon = brand();
    ctx.load_texture(
        "toolkit-brand",
        egui::ColorImage::from_rgba_unmultiplied(
            [icon.width as usize, icon.height as usize],
            &icon.rgba,
        ),
        egui::TextureOptions::LINEAR,
    )
}

pub fn wallpaper_texture(ctx: &Context) -> egui::TextureHandle {
    let bytes = include_bytes!("../assets/mobile-wallpaper.jpg");
    let decoded = image::load_from_memory_with_format(bytes, image::ImageFormat::Jpeg)
        .expect("bundled Android wallpaper is valid")
        .into_rgba8();
    ctx.load_texture(
        "mobile-wallpaper",
        egui::ColorImage::from_rgba_unmultiplied(
            [decoded.width() as usize, decoded.height() as usize],
            decoded.as_raw(),
        ),
        egui::TextureOptions::LINEAR,
    )
}

pub fn blurred_wallpaper_texture(ctx: &Context) -> egui::TextureHandle {
    let bytes = include_bytes!("../assets/mobile-wallpaper.jpg");
    let source = image::load_from_memory_with_format(bytes, image::ImageFormat::Jpeg)
        .expect("bundled Android wallpaper is valid");
    let blurred = source
        .resize(800, 800, image::imageops::FilterType::Triangle)
        .blur(9.)
        .into_rgba8();
    ctx.load_texture(
        "interface-blur",
        egui::ColorImage::from_rgba_unmultiplied(
            [blurred.width() as usize, blurred.height() as usize],
            blurred.as_raw(),
        ),
        egui::TextureOptions::LINEAR,
    )
}

#[derive(Clone, Copy)]
pub struct Frost {
    pub bounds: Rect,
    pub texture: egui::TextureId,
    pub uv: Rect,
    pub strength: u8,
}

#[derive(Clone, Copy)]
struct Wallpaper {
    texture: egui::TextureId,
    bounds: Rect,
    uv: Rect,
    tint: Color32,
}

pub fn frost_context(ctx: &Context, bounds: Rect, texture: &egui::TextureHandle, strength: u8) {
    let scene = (strength > 0 && bounds.is_positive()).then(|| Frost {
        bounds,
        texture: texture.id(),
        uv: cover_uv(bounds, texture.size_vec2()),
        strength,
    });
    ctx.data_mut(|data| data.insert_temp(egui::Id::new("card-frost"), scene));
}

pub fn wallpaper(ui: &Ui, bounds: Rect, texture: &egui::TextureHandle, tint: Color32, dim: f32) {
    wallpaper_on(ui.painter(), bounds, texture, tint, dim);
}

pub fn wallpaper_on(
    painter: &egui::Painter,
    bounds: Rect,
    texture: &egui::TextureHandle,
    tint: Color32,
    dim: f32,
) {
    if !bounds.is_positive() {
        return;
    }
    let uv = cover_uv(bounds, texture.size_vec2());
    painter.image(texture.id(), bounds, uv, Color32::WHITE);
    let tint = Color32::from_rgba_unmultiplied(tint.r(), tint.g(), tint.b(), (dim * 255.) as u8);
    painter.rect_filled(bounds, 0, tint);
    painter.ctx().data_mut(|data| {
        data.insert_temp(
            egui::Id::new("wallpaper"),
            Wallpaper {
                texture: texture.id(),
                bounds,
                uv,
                tint,
            },
        )
    });
}

pub fn clear_wallpaper(ctx: &Context) {
    ctx.data_mut(|data| data.remove::<Wallpaper>(egui::Id::new("wallpaper")));
}

fn scene(ctx: &Context) -> Option<Frost> {
    ctx.data(|data| data.get_temp::<Option<Frost>>(egui::Id::new("card-frost")))
        .flatten()
}

fn sample(scene: Frost, point: egui::Pos2) -> egui::Pos2 {
    scene.uv.min + ((point - scene.bounds.min) / scene.bounds.size()) * scene.uv.size()
}

pub fn frosted_shape(
    ctx: &Context,
    rect: Rect,
    corners: egui::CornerRadius,
    opacity: u8,
) -> Option<egui::Shape> {
    let scene = scene(ctx)?;
    let rect = rect.intersect(scene.bounds);
    if !rect.is_positive() {
        return None;
    }
    let uv = Rect::from_min_max(sample(scene, rect.min), sample(scene, rect.max));
    Some(egui::Shape::Rect(
        egui::epaint::RectShape::filled(rect, corners, Color32::from_white_alpha(opacity))
            .with_texture(scene.texture, uv),
    ))
}

pub fn scroll_fade(
    ui: &Ui,
    rect: Rect,
    offset: f32,
    content_height: f32,
    surface: Option<Color32>,
) {
    let painter = ui.painter().with_clip_rect(rect);
    let wallpaper = surface
        .is_none()
        .then(|| {
            ui.ctx()
                .data(|data| data.get_temp::<Wallpaper>(egui::Id::new("wallpaper")))
        })
        .flatten();
    let tint = surface.unwrap_or(ui.visuals().panel_fill);
    for (visible, top) in [
        (offset, true),
        (content_height - rect.height() - offset, false),
    ] {
        if visible <= 1. {
            continue;
        }
        let height = 16_f32.min(rect.height() / 3.);
        let edge = if top { rect.top() } else { rect.bottom() };
        let inside = if top { edge + height } else { edge - height };
        let band = |texture,
                    uv: &dyn Fn(egui::Pos2) -> egui::Pos2,
                    outer,
                    inner,
                    opacity,
                    color: Color32| {
            let mut mesh = egui::Mesh::with_texture(texture);
            for (x, y, alpha) in [
                (rect.left(), outer, opacity),
                (rect.right(), outer, opacity),
                (rect.right(), inner, 0.),
                (rect.left(), inner, 0.),
            ] {
                let pos = egui::pos2(x, y);
                mesh.vertices.push(egui::epaint::Vertex {
                    pos,
                    uv: uv(pos),
                    color: color.gamma_multiply(alpha),
                });
            }
            mesh.add_triangle(0, 1, 2);
            mesh.add_triangle(0, 2, 3);
            painter.add(egui::Shape::mesh(mesh));
        };
        let white_uv = |_| egui::epaint::WHITE_UV;
        if let Some(wallpaper) = wallpaper {
            if let Some(frost) = scene(ui.ctx()) {
                band(
                    frost.texture,
                    &|pos| sample(frost, pos),
                    edge,
                    inside,
                    0.6,
                    Color32::WHITE,
                );
            }
            let sharp_end = egui::lerp(edge..=inside, 0.8);
            band(
                wallpaper.texture,
                &|pos| {
                    wallpaper.uv.min
                        + ((pos - wallpaper.bounds.min) / wallpaper.bounds.size())
                            * wallpaper.uv.size()
                },
                edge,
                sharp_end,
                1.,
                Color32::WHITE,
            );
            band(
                egui::TextureId::default(),
                &white_uv,
                edge,
                sharp_end,
                1.,
                wallpaper.tint,
            );
        } else {
            band(
                egui::TextureId::default(),
                &white_uv,
                edge,
                inside,
                1.,
                tint,
            );
        }
    }
}

fn cover_uv(bounds: Rect, size: Vec2) -> Rect {
    let scale = (bounds.width() / size.x).max(bounds.height() / size.y);
    let visible = bounds.size() / scale;
    let inset = (Vec2::splat(1.) - Vec2::new(visible.x / size.x, visible.y / size.y)) * 0.5;
    Rect::from_min_max(
        egui::pos2(inset.x, inset.y),
        egui::pos2(1. - inset.x, 1. - inset.y),
    )
}

pub fn card<R>(ui: &mut Ui, content: impl FnOnce(&mut Ui) -> R) -> egui::InnerResponse<R> {
    let scene = ui
        .ctx()
        .data(|data| data.get_temp::<Option<Frost>>(egui::Id::new("card-frost")))
        .flatten();
    let index = scene.map(|_| ui.painter().add(egui::Shape::Noop));
    let result = surface(ui).show(ui, content);
    if let Some((scene, index)) = scene.zip(index) {
        let rect = result.response.rect.intersect(scene.bounds);
        if rect.is_positive() {
            let sample = |point: egui::Pos2| {
                let fraction = (point - scene.bounds.min) / scene.bounds.size();
                scene.uv.min + fraction * scene.uv.size()
            };
            let uv = Rect::from_min_max(sample(rect.min), sample(rect.max));
            let color = Color32::from_white_alpha((f32::from(scene.strength) * 2.55).round() as u8);
            let shape =
                egui::epaint::RectShape::filled(rect, ui.visuals().window_corner_radius, color)
                    .with_texture(scene.texture, uv);
            ui.painter().set(index, egui::Shape::Rect(shape));
        }
    }
    result
}

pub fn paint_icon(ui: &Ui, bounds: Rect, icon: Icon, color: Color32) {
    let painter = ui.painter();
    let unit = bounds.width() / 24.0;
    let at = |x, y| bounds.min + Vec2::new(x * unit, y * unit);
    let stroke = Stroke::new(1.65 * unit, color);
    let line = |points: &[(f32, f32)]| {
        painter.add(egui::Shape::line(
            points.iter().map(|&(x, y)| at(x, y)).collect(),
            stroke,
        ));
    };
    let rect = |x, y, x2, y2, round| {
        painter.rect_stroke(
            Rect::from_min_max(at(x, y), at(x2, y2)),
            round,
            stroke,
            egui::StrokeKind::Middle,
        );
    };
    match icon {
        Icon::Collapse | Icon::Expand => {
            rect(3., 4., 21., 20., 2);
            line(&[(9., 4.), (9., 20.)]);
            let points = if matches!(icon, Icon::Collapse) {
                [(16., 8.), (12., 12.), (16., 16.)]
            } else {
                [(13., 8.), (17., 12.), (13., 16.)]
            };
            line(&points);
        }
        Icon::Battery => {
            rect(3., 7., 19., 17., 2);
            line(&[(21., 10.), (21., 14.)]);
            line(&[(7., 12.), (13., 12.)]);
        }
        Icon::Imei => {
            rect(3., 5., 21., 19., 2);
            line(&[(7., 9.), (7., 15.)]);
            line(&[(10., 9.), (10., 15.)]);
            line(&[(13., 9.), (13., 15.)]);
            line(&[(17., 9.), (17., 15.)]);
        }
        Icon::Book => {
            line(&[
                (12., 6.),
                (8., 4.),
                (3., 4.),
                (3., 18.),
                (8., 18.),
                (12., 21.),
                (16., 18.),
                (21., 18.),
                (21., 4.),
                (16., 4.),
                (12., 6.),
                (12., 21.),
            ]);
        }
        Icon::Bolt => line(&[
            (13., 2.),
            (4., 14.),
            (11., 14.),
            (10., 22.),
            (20., 10.),
            (13., 10.),
            (13., 2.),
        ]),
        Icon::Power => {
            line(&[(12., 3.), (12., 12.)]);
            line(&[
                (7., 6.),
                (4., 9.),
                (4., 16.),
                (8., 20.),
                (16., 20.),
                (20., 16.),
                (20., 9.),
                (17., 6.),
            ]);
        }
        Icon::Logs => {
            rect(3., 5., 21., 19., 2);
            line(&[
                (5., 13.),
                (8., 13.),
                (11., 9.),
                (14., 15.),
                (17., 11.),
                (19., 11.),
            ]);
        }
        Icon::Wifi => {
            line(&[(3., 8.), (7., 5.), (12., 4.), (17., 5.), (21., 8.)]);
            line(&[(6., 12.), (9., 10.), (15., 10.), (18., 12.)]);
            line(&[(9., 16.), (12., 14.), (15., 16.)]);
            painter.circle_filled(at(12., 19.), unit, color);
        }
        Icon::Terminal => {
            rect(3., 5., 21., 19., 2);
            line(&[(7., 9.), (10., 12.), (7., 15.)]);
            line(&[(13., 15.), (17., 15.)]);
        }
        Icon::ScreenTest => {
            rect(4., 4., 20., 20., 2);
            line(&[(9., 12.), (15., 12.)]);
            line(&[(12., 9.), (12., 15.)]);
        }
        Icon::Info => {
            painter.circle_stroke(at(12., 12.), 9. * unit, stroke);
            line(&[(12., 11.), (12., 17.)]);
            painter.circle_filled(at(12., 8.), unit, color);
        }
        Icon::Home => {
            line(&[(3., 11.), (12., 3.), (21., 11.)]);
            line(&[
                (6., 9.),
                (6., 21.),
                (10., 21.),
                (10., 15.),
                (14., 15.),
                (14., 21.),
                (18., 21.),
                (18., 9.),
            ]);
        }
        Icon::Phone => {
            rect(7., 2., 17., 22., 3);
            line(&[(10., 18.), (14., 18.)]);
        }
        Icon::Folder => line(&[
            (3., 20.),
            (3., 5.),
            (10., 5.),
            (12., 8.),
            (21., 8.),
            (21., 20.),
            (3., 20.),
        ]),
        Icon::Apps => {
            for (x, y) in [(4., 4.), (14., 4.), (4., 14.), (14., 14.)] {
                rect(x, y, x + 6., y + 6., 1);
            }
        }
        Icon::Tools => {
            line(&[
                (5., 20.),
                (4., 17.),
                (13., 8.),
                (13., 4.),
                (16., 3.),
                (16., 7.),
                (20., 7.),
                (21., 4.),
                (21., 9.),
                (18., 12.),
                (15., 12.),
                (7., 20.),
                (5., 20.),
            ]);
        }
        Icon::Settings => {
            for y in [6., 12., 18.] {
                line(&[(3., y), (21., y)]);
            }
            for (x, y) in [(7., 6.), (16., 12.), (10., 18.)] {
                painter.circle(at(x, y), 2.4 * unit, ui.visuals().panel_fill, stroke);
            }
        }
        Icon::Refresh => {
            line(&[
                (19., 8.),
                (16., 4.),
                (9., 4.),
                (5., 8.),
                (4., 14.),
                (8., 19.),
                (15., 20.),
                (20., 16.),
            ]);
            line(&[(19., 3.), (19., 8.), (14., 8.)]);
        }
        Icon::Install => {
            line(&[(4., 14.), (4., 20.), (20., 20.), (20., 14.)]);
            line(&[(12., 3.), (12., 15.)]);
            line(&[(8., 11.), (12., 15.), (16., 11.)]);
        }
        Icon::Camera => {
            line(&[
                (3., 19.),
                (3., 7.),
                (8., 7.),
                (10., 4.),
                (14., 4.),
                (16., 7.),
                (21., 7.),
                (21., 19.),
                (3., 19.),
            ]);
            painter.circle_stroke(at(12., 13.), 3.5 * unit, stroke);
        }
        Icon::Check => line(&[(5., 12.), (10., 17.), (20., 7.)]),
        Icon::Link => {
            line(&[
                (10., 7.),
                (13., 4.),
                (18., 4.),
                (20., 7.),
                (20., 10.),
                (16., 14.),
            ]);
            line(&[
                (8., 10.),
                (4., 14.),
                (4., 18.),
                (7., 20.),
                (11., 20.),
                (14., 17.),
            ]);
            line(&[(9., 15.), (15., 9.)]);
        }
        Icon::Spark => line(&[
            (12., 2.),
            (14., 9.),
            (22., 12.),
            (14., 15.),
            (12., 22.),
            (10., 15.),
            (2., 12.),
            (10., 9.),
            (12., 2.),
        ]),
        Icon::Exit => {
            line(&[(10., 4.), (4., 4.), (4., 20.), (10., 20.)]);
            line(&[(8., 12.), (21., 12.), (16., 7.)]);
            line(&[(21., 12.), (16., 17.)]);
        }
    }
}

pub fn icon(ui: &mut Ui, glyph: Icon, size: f32, color: Color32) {
    let (bounds, _) = ui.allocate_exact_size(Vec2::splat(size), Sense::hover());
    if ui.is_rect_visible(bounds) {
        paint_icon(ui, bounds, glyph, color);
    }
}

pub fn nav_item(
    ui: &mut Ui,
    glyph: Icon,
    label: &str,
    selected: bool,
    center: Option<f32>,
) -> egui::Response {
    let (bounds, response) =
        ui.allocate_exact_size(Vec2::new(ui.available_width(), 42.0), Sense::click());
    response.widget_info(|| {
        egui::WidgetInfo::selected(
            egui::WidgetType::SelectableLabel,
            ui.is_enabled(),
            selected,
            label,
        )
    });
    let style = ui.style().interact_selectable(&response, selected);
    let accent = ui.visuals().hyperlink_color;
    let hover = interaction_progress(ui, &response);
    let active = ui
        .ctx()
        .animate_bool(response.id.with("selected"), selected);
    let fill = ui
        .visuals()
        .selection
        .bg_fill
        .gamma_multiply(active)
        .lerp_to_gamma(style.weak_bg_fill, hover * (1. - active));
    if active > 0. || hover > 0. {
        ui.painter().rect(
            bounds.shrink(press_progress(ui, &response)),
            9,
            fill,
            Stroke::NONE,
            egui::StrokeKind::Inside,
        );
    }
    if active > 0. {
        ui.painter().rect_filled(
            Rect::from_center_size(
                bounds.left_center() + Vec2::new(2., 0.),
                Vec2::new(3., 20. * active),
            ),
            2,
            accent,
        );
    }
    paint_icon(
        ui,
        Rect::from_center_size(
            if let Some(center) = center {
                egui::pos2(center, bounds.center().y)
            } else {
                bounds.left_center() + Vec2::new(25., 0.)
            },
            Vec2::splat(18.),
        ),
        glyph,
        ui.visuals().text_color().lerp_to_gamma(accent, active),
    );
    if center.is_none() {
        ui.painter().text(
            bounds.left_center() + Vec2::new(47., 0.),
            egui::Align2::LEFT_CENTER,
            label,
            egui::TextStyle::Button.resolve(ui.style()),
            style.text_color(),
        );
    }
    response
}

pub fn button(ui: &mut Ui, glyph: Icon, label: &str) -> egui::Response {
    control(ui, Some(glyph), label, false)
}

fn interaction_progress(ui: &Ui, response: &egui::Response) -> f32 {
    ui.ctx().animate_bool(
        response.id.with("hover"),
        response.enabled() && (response.hovered() || response.has_focus()),
    )
}

fn press_progress(ui: &Ui, response: &egui::Response) -> f32 {
    ui.ctx().animate_bool_with_time(
        response.id.with("press"),
        response.is_pointer_button_down_on(),
        ui.style().animation_time * 0.55,
    )
}

fn control_fill(ui: &Ui, response: &egui::Response) -> Color32 {
    let widgets = &ui.visuals().widgets;
    if response.enabled() {
        widgets.inactive.weak_bg_fill.lerp_to_gamma(
            widgets.hovered.weak_bg_fill,
            interaction_progress(ui, response),
        )
    } else {
        widgets.noninteractive.weak_bg_fill
    }
}

pub fn icon_button(ui: &mut Ui, glyph: Icon, label: &str) -> egui::Response {
    let (bounds, response) = ui.allocate_exact_size(Vec2::splat(34.), Sense::click());
    response.widget_info(|| {
        egui::WidgetInfo::labeled(egui::WidgetType::Button, ui.is_enabled(), label)
    });
    let style = ui.style().interact(&response);
    ui.painter().rect(
        bounds.shrink(press_progress(ui, &response)),
        8,
        control_fill(ui, &response),
        style.bg_stroke,
        egui::StrokeKind::Inside,
    );
    paint_icon(
        ui,
        Rect::from_center_size(bounds.center(), Vec2::splat(17.)),
        glyph,
        style.text_color(),
    );
    response.on_hover_text(label)
}

pub fn action(ui: &mut Ui, label: &str, primary: bool) -> egui::Response {
    control(ui, None, label, primary)
}

fn control(ui: &mut Ui, glyph: Option<Icon>, label: &str, primary: bool) -> egui::Response {
    let galley = ui.painter().layout_no_wrap(
        label.to_owned(),
        egui::TextStyle::Button.resolve(ui.style()),
        Color32::PLACEHOLDER,
    );
    let icon_width = if glyph.is_some() { 26. } else { 0. };
    let content_width = galley.size().x + icon_width;
    let (rect, response) = ui.allocate_exact_size(
        Vec2::new((content_width + 29.).max(114.), 36.),
        Sense::click(),
    );
    response.widget_info(|| {
        egui::WidgetInfo::labeled(egui::WidgetType::Button, ui.is_enabled(), label)
    });
    let style = ui.style().interact(&response);
    let accent = ui.visuals().hyperlink_color;
    let foreground = if primary && ui.is_enabled() {
        Color32::from_rgb(16, 24, 36)
    } else {
        style.text_color()
    };
    let fill = if primary && ui.is_enabled() {
        accent.lerp_to_gamma(Color32::WHITE, interaction_progress(ui, &response) * 0.18)
    } else {
        control_fill(ui, &response)
    };
    ui.painter().rect(
        rect.shrink(press_progress(ui, &response)),
        8,
        fill,
        style.bg_stroke,
        egui::StrokeKind::Inside,
    );
    let top_left = rect.center() - Vec2::new(content_width / 2., galley.size().y / 2.);
    if let Some(glyph) = glyph {
        let color = if ui.is_enabled() {
            accent
        } else {
            style.text_color()
        };
        let icon_bounds = Rect::from_center_size(
            egui::pos2(top_left.x + 9., rect.center().y),
            Vec2::splat(17.),
        );
        paint_icon(ui, icon_bounds, glyph, color);
    }
    ui.painter()
        .galley(top_left + Vec2::new(icon_width, 0.), galley, foreground);
    response
}

pub fn dropdown<R>(
    ui: &mut Ui,
    id: impl std::hash::Hash,
    text: &str,
    width: f32,
    leading_icon: Option<Icon>,
    compact: bool,
    menu: impl FnOnce(&mut Ui) -> R,
) {
    let id = ui.make_persistent_id(id);
    let (rect, response) = ui.allocate_exact_size(Vec2::new(width, 34.), Sense::click());
    response.widget_info(|| {
        egui::WidgetInfo::labeled(egui::WidgetType::ComboBox, ui.is_enabled(), text)
    });
    if response.clicked() {
        ui.memory_mut(|memory| memory.toggle_popup(id));
    }
    let opening = ui.ctx().animate_bool(
        id.with("opening"),
        ui.memory(|memory| memory.is_popup_open(id)),
    );
    let style = ui.style().interact(&response);
    ui.painter().rect(
        rect.shrink(press_progress(ui, &response)),
        8,
        control_fill(ui, &response),
        style.bg_stroke,
        egui::StrokeKind::Inside,
    );
    if let Some(glyph) = leading_icon {
        paint_icon(
            ui,
            Rect::from_center_size(rect.left_center() + Vec2::new(14., 0.), Vec2::splat(16.)),
            glyph,
            style.text_color(),
        );
    }
    if !compact {
        let label_rect = Rect::from_min_max(
            rect.min + Vec2::new(if leading_icon.is_some() { 28. } else { 24. }, 2.),
            rect.max - Vec2::new(24., 2.),
        );
        let mut job = egui::text::LayoutJob::simple_singleline(
            text.into(),
            egui::TextStyle::Button.resolve(ui.style()),
            style.text_color(),
        );
        job.wrap.max_width = label_rect.width().max(1.);
        job.wrap.max_rows = 1;
        job.wrap.break_anywhere = true;
        let galley = ui.painter().layout_job(job);
        let anchor = if leading_icon.is_some() {
            egui::Align2::LEFT_CENTER
        } else {
            egui::Align2::CENTER_CENTER
        };
        let point = if leading_icon.is_some() {
            label_rect.left_center()
        } else {
            label_rect.center()
        };
        ui.painter().with_clip_rect(label_rect).galley(
            anchor.anchor_size(point, galley.size()).min,
            galley,
            style.text_color(),
        );
    }
    let caret = rect.right_center() - Vec2::new(13., 0.);
    let tip = 2. * (1. - 2. * opening);
    ui.painter().add(egui::Shape::line(
        vec![
            caret + Vec2::new(-4., -tip),
            caret + Vec2::new(0., tip),
            caret + Vec2::new(4., -tip),
        ],
        Stroke::new(1.4_f32, style.text_color()),
    ));
    ui.scope(|ui| {
        ui.spacing_mut().menu_margin = egui::Margin::ZERO;
        let visuals = ui.visuals_mut();
        visuals.window_fill = Color32::TRANSPARENT;
        visuals.window_stroke = Stroke::NONE;
        visuals.popup_shadow = egui::epaint::Shadow::NONE;
        egui::popup::popup_below_widget(
            ui,
            id,
            &response,
            egui::popup::PopupCloseBehavior::CloseOnClick,
            |ui| {
                ui.multiply_opacity(0.65 + 0.35 * opening);
                let placeholder = ui.painter().add(egui::Shape::Noop);
                let tint = ui.visuals().panel_fill;
                let result = egui::Frame::new()
                    .inner_margin(5)
                    .corner_radius(8)
                    .stroke(Stroke::new(
                        1_f32,
                        ui.visuals().widgets.noninteractive.bg_stroke.color,
                    ))
                    .fill(Color32::from_rgba_unmultiplied(
                        tint.r(),
                        tint.g(),
                        tint.b(),
                        if scene(ui.ctx()).is_some() { 240 } else { 255 },
                    ))
                    .show(ui, |ui| {
                        ui.set_min_width(if compact {
                            148.
                        } else {
                            (width - 22.).max(90.)
                        });
                        ui.spacing_mut().interact_size.y = 23.;
                        menu(ui)
                    });
                if let Some(shape) = frosted_shape(ui.ctx(), result.response.rect, 8.into(), 255) {
                    ui.painter().set(placeholder, shape);
                }
            },
        );
    });
}

pub fn tile(ui: &mut Ui, glyph: Icon, title: &str, description: &str) -> egui::Response {
    let (bounds, response) =
        ui.allocate_exact_size(Vec2::new(ui.available_width(), 108.), Sense::click());
    response.widget_info(|| {
        egui::WidgetInfo::labeled(egui::WidgetType::Button, ui.is_enabled(), title)
    });
    let accent = ui.visuals().hyperlink_color;
    let interaction = ui.style().interact(&response);
    let hover = interaction_progress(ui, &response);
    let base = ui.visuals().window_fill;
    let [r, g, b, _] = ui
        .visuals()
        .widgets
        .hovered
        .weak_bg_fill
        .to_srgba_unmultiplied();
    let fill = base.lerp_to_gamma(Color32::from_rgba_unmultiplied(r, g, b, base.a()), hover);
    let surface = bounds.shrink(press_progress(ui, &response));
    if let Some(frost) = scene(ui.ctx()) {
        if let Some(shape) = frosted_shape(
            ui.ctx(),
            surface,
            13.into(),
            (f32::from(frost.strength) * 2.55).round() as u8,
        ) {
            ui.painter().add(shape);
        }
    }
    ui.painter().rect(
        surface,
        13,
        fill,
        interaction.bg_stroke,
        egui::StrokeKind::Inside,
    );
    let icon_center = bounds.min + Vec2::new(35., 35.);
    ui.painter().rect_filled(
        Rect::from_center_size(icon_center, Vec2::splat(36.)),
        9,
        accent.gamma_multiply(0.15 + 0.14 * hover),
    );
    paint_icon(
        ui,
        Rect::from_center_size(icon_center, Vec2::splat(21.)),
        glyph,
        accent,
    );
    ui.painter().text(
        bounds.min + Vec2::new(63., 35.),
        egui::Align2::LEFT_CENTER,
        title,
        egui::FontId::proportional(16.),
        ui.visuals().text_color(),
    );
    let caption = ui.painter().layout(
        description.to_owned(),
        egui::TextStyle::Body.resolve(ui.style()),
        ui.visuals().weak_text_color(),
        (bounds.width() - 36.).max(1.),
    );
    ui.painter().galley(
        bounds.min + Vec2::new(18., 62.),
        caption,
        ui.visuals().weak_text_color(),
    );
    response
}

pub fn surface(ui: &Ui) -> egui::Frame {
    egui::Frame::new()
        .fill(ui.visuals().window_fill)
        .corner_radius(ui.visuals().window_corner_radius)
        .inner_margin(16)
        .stroke(Stroke::new(
            1.0_f32,
            ui.visuals().widgets.noninteractive.bg_stroke.color,
        ))
}

pub fn aurora(ui: &Ui, bounds: Rect) {
    let mut mesh = egui::Mesh::default();
    let bands = 10;
    for row in 0..=bands {
        for column in 0..=bands {
            let x = column as f32 / bands as f32;
            let y = row as f32 / bands as f32;
            let mint = (1. - ((x - 0.92).powi(2) + (y - 0.08).powi(2)) * 3.2).max(0.);
            let violet = (1. - ((x - 0.14).powi(2) + (y - 0.14).powi(2)) * 4.).max(0.);
            mesh.colored_vertex(
                bounds.min + Vec2::new(x * bounds.width(), y * bounds.height()),
                Color32::from_rgb(
                    (16. + 17. * violet + 6. * mint) as u8,
                    (21. + 10. * violet + 25. * mint) as u8,
                    (34. + 27. * violet + 14. * mint) as u8,
                ),
            );
        }
    }
    for row in 0..bands {
        for column in 0..bands {
            let i = row * (bands + 1) + column;
            mesh.add_triangle(i, i + 1, i + bands + 1);
            mesh.add_triangle(i + 1, i + bands + 2, i + bands + 1);
        }
    }
    ui.painter().add(egui::Shape::mesh(mesh));
}
