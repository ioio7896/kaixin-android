//! HCCR handwriting preprocessing.
//!
//! Ported from the former C implementation (derived from Ismantic/Handwritten,
//! Apache-2.0). The pipeline is identical and keeps the byte-level behaviour the
//! model was trained with:
//!   1. grayscale input (255 = white, 0 = ink)
//!   2. foreground bounding box (pixels < 220)
//!   3. crop, scale the long edge to 56 with a separable triangular (PIL
//!      compatible) bilinear filter
//!   4. centre on a 64x64 white canvas
//!   5. flip and normalise to `float[64 * 64]`

pub const CANVAS_SIZE: usize = 64;
pub const CONTENT_SIZE: usize = 56;
pub const FOREGROUND_THRESHOLD: u8 = 220;

pub fn preprocess(gray: &[u8], width: usize, height: usize) -> Option<Vec<f32>> {
    if width == 0 || height == 0 || width > 512 || height > 512 {
        return None;
    }
    if gray.len() < width.saturating_mul(height) {
        return None;
    }

    let mut min_x = width;
    let mut min_y = height;
    let mut max_x: isize = -1;
    let mut max_y: isize = -1;
    for y in 0..height {
        let row = y * width;
        for x in 0..width {
            if gray[row + x] < FOREGROUND_THRESHOLD {
                min_x = min_x.min(x);
                max_x = max_x.max(x as isize);
                min_y = min_y.min(y);
                max_y = max_y.max(y as isize);
            }
        }
    }
    if max_x < 0 || max_y < 0 {
        return None;
    }

    let crop_w = (max_x as usize) - min_x + 1;
    let crop_h = (max_y as usize) - min_y + 1;
    let mut cropped = vec![0u8; crop_w * crop_h];
    for y in 0..crop_h {
        let src = (min_y + y) * width + min_x;
        let dst = y * crop_w;
        cropped[dst..dst + crop_w].copy_from_slice(&gray[src..src + crop_w]);
    }

    let max_dim = crop_w.max(crop_h);
    let scale = CONTENT_SIZE as f32 / max_dim as f32;
    let new_w = ((crop_w as f32 * scale + 0.5) as usize).max(1);
    let new_h = ((crop_h as f32 * scale + 0.5) as usize).max(1);

    let horizontal = resample_pass(&cropped, crop_w, crop_h, new_w, crop_h, true)?;
    let resized = resample_pass(&horizontal, new_w, crop_h, new_w, new_h, false)?;

    let mut canvas = vec![255u8; CANVAS_SIZE * CANVAS_SIZE];
    let offset_x = (CANVAS_SIZE - new_w) / 2;
    let offset_y = (CANVAS_SIZE - new_h) / 2;
    for y in 0..new_h {
        let src = y * new_w;
        let dst = (offset_y + y) * CANVAS_SIZE + offset_x;
        canvas[dst..dst + new_w].copy_from_slice(&resized[src..src + new_w]);
    }

    let mut out = vec![0f32; CANVAS_SIZE * CANVAS_SIZE];
    for (index, value) in canvas.iter().enumerate() {
        out[index] = (255 - *value) as f32 / 255.0;
    }
    Some(out)
}

fn resample_pass(
    src: &[u8],
    src_w: usize,
    src_h: usize,
    dst_w: usize,
    dst_h: usize,
    horizontal: bool,
) -> Option<Vec<u8>> {
    let out_dim = if horizontal { dst_w } else { dst_h };
    let in_dim = if horizontal { src_w } else { src_h };
    if out_dim == 0 || in_dim == 0 {
        return None;
    }
    let scale = in_dim as f32 / out_dim as f32;
    let filterscale = scale.max(1.0);
    let inv_filterscale = 1.0 / filterscale;
    let max_kernel = (2.0 * filterscale + 2.0) as usize;

    let mut begins = vec![0usize; out_dim];
    let mut ends = vec![0usize; out_dim];
    let mut weights = vec![0f32; out_dim * max_kernel.max(1)];

    for xx in 0..out_dim {
        let center = (xx as f32 + 0.5) * scale;
        let mut begin = (center - filterscale + 0.5) as isize;
        if begin < 0 {
            begin = 0;
        }
        let mut end = (center + filterscale + 0.5) as isize;
        if end > in_dim as isize {
            end = in_dim as isize;
        }
        if end <= begin {
            end = (begin + 1).min(in_dim as isize);
        }
        let len = (end - begin) as usize;
        let base = xx * max_kernel.max(1);
        let mut sum = 0f32;
        for x in 0..len {
            let distance = ((begin + x as isize) as f32 + 0.5 - center) * inv_filterscale;
            let weight = (1.0 - distance.abs()).max(0.0);
            weights[base + x] = weight;
            sum += weight;
        }
        if sum > 0.0 {
            for x in 0..len {
                weights[base + x] /= sum;
            }
        }
        begins[xx] = begin as usize;
        ends[xx] = end as usize;
    }

    let mut dst = vec![0u8; dst_w * dst_h];
    for y in 0..dst_h {
        for x in 0..dst_w {
            let out_index = if horizontal { x } else { y };
            let src_row = if horizontal { y } else { x };
            let begin = begins[out_index];
            let end = ends[out_index];
            let base = out_index * max_kernel.max(1);
            let mut sum = 0f32;
            for k in 0..(end - begin) {
                let value = if horizontal {
                    src[src_row * src_w + begin + k]
                } else {
                    src[(begin + k) * src_w + src_row]
                };
                sum += value as f32 * weights[base + k];
            }
            let rounded = (sum + if sum >= 0.0 { 0.5 } else { -0.5 }) as i32;
            dst[y * dst_w + x] = rounded.clamp(0, 255) as u8;
        }
    }
    Some(dst)
}
